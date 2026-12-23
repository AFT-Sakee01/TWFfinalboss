package dev.twf.finalboss.boss;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** The first four-rider slot is shared by solo and cooperative parties. No hostile collision strips. */
final class OathCast extends Cast {
    static final int IMPACT=90, FALL=18, EXPOSED=120;
    static final int[] COLORS={0xff76bc,0x66ceff,0x94fa6d};
    private final Vec3 deck, perch, entry;
    OathCast(ApocalypseKnight k){
        super(k,18);
        entry=k.position();
        deck=k.arena.nearestDeck(k.center(),1.05);
        perch=deck.add(0,3.15,0);
    }
    @Override String name(){return t<52?"天启·四骑同征":"三骑叛誓";}
    private static double ease(double f){
        f=Math.min(1,Math.max(0,f));
        return f*f*(3-2*f);
    }
    static int snap(int i){return 52+i*8;}
    static Vec3 halt(Vec3 deck,double radius,int i){
        double a=Math.PI*(-.88+2*i/3.);
        double r=Math.min(10,radius*.69);
        return deck.add(r*Math.cos(a),.65,r*Math.sin(a));
    }
    static void horse(Fx fx,int i,int t,Vec3 stall,Vec3 halt,Vec3 perch){
        int launch=4+i*8;
        Vec3 at=stall.lerp(halt,ease((t-launch)/24.));
        double run=Math.max(0,(t-74.)/(IMPACT-74));
        if(run>0)at=halt.lerp(perch,run*run).add(0,.74*Math.sin(run*Math.PI),0);
        Vec3 look=halt.subtract(stall).multiply(1,0,1).normalize();
        Vec3 toward=perch.subtract(halt).multiply(1,0,1).normalize();
        double turn=ease((t-snap(i)+3)/10.);
        double angle=Math.atan2(look.z,look.x);
        double diff=Math.atan2(toward.z,toward.x)-angle;
        angle+=Math.atan2(Math.sin(diff),Math.cos(diff))*turn;
        Vec3 front=new Vec3(Math.cos(angle),0,Math.sin(angle));
        fx.shape(Fx.Kind.OATH,at,at.add(front),COLORS[i],i*256+t);
    }
    @Override void tick(){
        var fx=boss.fx();
        if(t==0){
            boss.hint("§6天启 · 四骑同征");
            boss.sound(boss.position(),SoundEvents.BELL_BLOCK,.68f);
        }
        if(t<=IMPACT){
            boss.pose(entry.lerp(perch,ease(t/42.)),boss.focus().position(),true);
            for(int i=0;i<3;i++){
                var stall=boss.site(i+1).add(0,2.45,0);
                var post=halt(deck,boss.radius(),i);
                horse(fx,i,t,stall,post,perch);
                if(t==4+i*8){
                    fx.burst(stall,COLORS[i]);
                    boss.sound(stall,SoundEvents.HORSE_GALLOP,.86f+.13f*i);
                }
                if(t==snap(i)){
                    boss.sound(post,SoundEvents.CHAIN_BREAK,.8f+.2f*i);
                    fx.burst(post.add(0,1.45,0),COLORS[i]);
                    fx.cue(Fx.Cue.SHOCK,post,post.add(2,0,0),COLORS[i],7);
                }
            }
            if(t==44)boss.sound(perch,SoundEvents.TRIDENT_THROW.value(),.61f);
            if(t==74)for(var player:boss.team())boss.soundAtEar(player,SoundEvents.HORSE_ANGRY,.88f);
            if(t==IMPACT){
                boss.unseat();
                boss.sound(perch,SoundEvents.GENERIC_EXPLODE.value(),.62f);
                fx.burst(perch.add(0,1,0),0xfff6ac);
                fx.cue(Fx.Cue.SHOCK,perch,perch.add(6,0,0),0xffeb8b,15);
                for(var p:boss.team()){
                    if(p.connection==null)continue;
                    p.connection.send(new ClientboundSetTitlesAnimationPacket(4,43,13));
                    p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("§f纵使世界走向终结，亦无人愿再追随你。")));
                    p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("§6三骑叛誓")));
                }
            }
        }else{
            double u=(t-IMPACT)/(double)FALL;
            boss.pose(perch.lerp(deck,u*u).add(0,.44*Math.sin(u*Math.PI),0),boss.focus().position(),true);
            if(t==IMPACT+FALL){
                boss.hint("§a骑士坠马 · 破甲 6 秒 · 受到伤害 ×1.5");
                fx.crash(perch,deck,0x83ffd7,21);
                finish(deck,EXPOSED,true);
            }
        }
    }
}
