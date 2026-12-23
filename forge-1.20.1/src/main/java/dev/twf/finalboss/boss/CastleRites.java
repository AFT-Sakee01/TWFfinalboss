package dev.twf.finalboss.boss;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.PatternGeometry.*;

/** The three relay turrets and the NE rope belong to the roof.
 * The distant, silent bell is a different piece of the structure. */
final class CastleRites {
    private static final int BLUE=0x59cdff, WHITE=0xeaffff, GOLD=0xffca59, VIOLET=0xb580ff, GREEN=0x62ffbd;
    private CastleRites() {}

    private static Vec3 stall(ApocalypseKnight k,int slot) {
        // Raise the ghost above the relay operator and the breakable lock.
        return k.site(slot).add(0,2.45,0);
    }
    static void cages(ApocalypseKnight k,int time,boolean[] returned) {
        if(!k.arena.natural || time%2!=0) return;
        boolean coop=returned!=null;
        for(int slot=1;slot<=3;slot++) {
            int wait=(slot-1)*(coop?40:RIDER_INTERVAL)+(coop?8:4);
            Vec3 p=stall(k,slot);
            if(time==0) k.fx().cue(Fx.Cue.STAMP,p,k.center(),VIOLET,wait);
            boolean caught=coop && returned[slot];
            if(time>=wait && !caught) continue;
            int color=caught?GREEN:VIOLET;
            k.fx().ring(p,1.95,color);
            for(int i=0;i<8;i++) {
                Vec3 foot=p.add(radial(i*Math.PI/4,1.93));
                k.fx().line(foot,foot.add(0,3.45,0),color,.096);
            }
        }
    }

    static void release(ApocalypseKnight k,int slot,Vec3 start) {
        if(!k.arena.natural) return;
        Vec3 p=stall(k,slot);
        k.fx().cue(Fx.Cue.ARC,p,start,BLUE,6);
        k.fx().burst(p,GOLD);
        k.sound(p,SoundEvents.CHAIN_BREAK,1.2f);
    }

    /** A pair of hoof prints brackets the actual three-block collision strip. */
    static void tracks(ApocalypseKnight k,Vec3 from,Vec3 to,int tick) {
        if(!k.arena.natural || tick%2!=0) return;
        Vec3 v=direction(from,to), across=new Vec3(v.z,0,-v.x);
        int count=Math.max(1,(int)(distance(from,to)/2.9));
        for(int i=0;i<count;i++) {
            Vec3 p=from.lerp(to,(i+.5)/count).add(0,.088,0);
            for(int side:new int[]{-1,1}) {
                Vec3 edge=p.add(across.scale(side*1.39));
                k.fx().line(edge,edge.add(v.scale(.72)),BLUE,.133);
                k.fx().line(edge,edge.add(across.scale(-side*.27)),WHITE,.097);
            }
        }
    }

    static void recall(ApocalypseKnight k,int slot,Vec3 end,int remaining) {
        if(!k.arena.natural) return;
        Vec3 p=stall(k,slot);
        k.fx().cue(Fx.Cue.DRAW,end.add(0,1,0),p,GREEN,8);
        k.fx().cue(Fx.Cue.STAMP,p,k.center(),GREEN,remaining);
        k.sound(p,SoundEvents.CHAIN_PLACE,.72f);
    }

    static void rope(ApocalypseKnight k,int age,boolean bound) {
        if(!k.arena.natural || age<0 || age%2!=0) return;
        Vec3 p=k.site(4).add(0,1,-1.86);
        if(age==0) {
            k.sound(p,SoundEvents.BELL_BLOCK,.76f);
            k.fx().cue(Fx.Cue.DRAW,p,p.add(0,17,0),GOLD,10);
        }
        Vec3 top=p.add(0,17,0);
        Vec3 knot=p.add(0,Math.min(7,age*.65),0);
        int color=bound?GREEN:GOLD;
        k.fx().line(knot,top,color,.23);
        k.fx().ring(knot,.62,color);
        k.fx().dot(knot,.29,WHITE);
        Vec3 target=k.position().add(0,1.35,0);
        if(age>0) k.fx().line(top,top.lerp(target,Math.min(1,age/12.)),color,.126);
        if(bound) for(int i=0;i<3;i++)
            k.fx().ring(target.add(0,i*.46,0),1.65-i*.16,GREEN);
    }

    static void hollow(ApocalypseKnight k,int tick,Vec3 p,int outer,int delay) {
        if(!k.arena.natural) return;
        Vec3 bell=k.arena.landmarks.bell();
        int turn=TREMOR_HIT+1;
        if(tick==0 || tick==turn) {
            boolean back=tick==turn;
            if(bell!=null) {
                k.fx().cue(Fx.Cue.DRAW,back?bell:p,back?p:bell,BLUE,back?16:20);
                k.sound(bell,SoundEvents.BELL_BLOCK,back?.7f:1.34f);
            }
            // Echo at each ear even when the outer bell is well beyond sound range.
            for(var viewer:k.team()) k.soundAtEar(viewer,SoundEvents.BELL_BLOCK,back?.72f:1.36f);
        }
        if(tick%2!=0) return;
        boolean back=tick>=turn;
        double distance=back?outer-(outer-3)*(tick-turn)/(double)delay:3.*tick/TREMOR_HIT;
        for(int i=0;i<16;i++) {
            Vec3 dir=radial(i*Math.PI/8,1);
            Vec3 tip=p.add(dir.scale(distance)).add(0,.14,0);
            if(!k.arena.onDeck(tip)) continue;
            Vec3 base=tip.add(dir.scale(back?.83:-.62));
            Vec3 side=new Vec3(-dir.z,0,dir.x).scale(.39);
            k.fx().line(base.add(side),tip,BLUE,.13);
            k.fx().line(base.subtract(side),tip,WHITE,.106);
        }
    }
}
