package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class HunterGameTests {
    private static ApocalypseKnight start(GameTestHelper h, EncounterTests.Pilot p,int id) {
        Vec3 center=h.absoluteVec(new Vec3(12.5,130,12.5));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(new TowerArena(h.getLevel(),center,10,false),id);
        p.setPos(center);
        h.assertTrue(k.join(p),"Pilot not admitted");
        k.countdown=0;
        for(int i=0;i<85 && k.cast==null;i++) { tick(k,p); }
        h.assertTrue(k.cast!=null && k.cast.id==id,"Missing cast "+id);
        return k;
    }
    private static Fx.Frame tick(ApocalypseKnight k, EncounterTests.Pilot p) {
        k.tickCount++;
        k.tick();
        return Fx.take(p);
    }

    private static final class Tracks {
        final int[] age=new int[12];
        final Vec3[] ends=new Vec3[12];
        int live,spent,exits,impacts,longest;

        void observe(GameTestHelper h,ApocalypseKnight k,Fx.Frame frame) {
            int seen=0;
            for(var s:frame.shapes()) {
                if(s.kind()!=Fx.Kind.HUNTER && s.kind()!=Fx.Kind.HUNTER_HIT) continue;
                int slot=s.color()>>>24, bit=1<<slot;
                if(s.kind()==Fx.Kind.HUNTER_HIT) {
                    h.assertTrue((live&bit)!=0,"Duplicate detonation");
                    if(!k.arena.flight.contains(s.b())) exits++;
                    else impacts++;
                    live&=~bit;
                    continue;
                }
                age[slot]++;
                h.assertTrue(Math.abs(s.width())==age[slot],"Missile age skipped a tick");
                if(ends[slot]!=null) h.assertTrue(s.a().distanceToSqr(ends[slot])<1e-8,"Broken missile path");
                ends[slot]=s.b();
                if((s.color()&0xffffff)==HunterSalvo.SPENT) spent|=bit;
                else h.assertTrue((spent&bit)==0,"A spent missile rearmed");
                longest=Math.max(longest,age[slot]);
                live|=bit;
                seen|=bit;
            }
            h.assertTrue((live&~seen)==0,"A missile vanished before leaving the castle");
        }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void missileRoutes(GameTestHelper h) {
        var failures=new java.util.ArrayList<String>();
        for(int id:new int[]{606,706}) for(int mode=0;mode<(id==706?7:4);mode++) {
            var p=new EncounterTests.Pilot(h);
            var k=start(h,p,id);
            var shell=new HashMap<BlockPos,BlockState>();
            int shots=0, alerts=0, turn=0;
            var tracks=new Tracks();
            boolean changed=false;
            Vec3[] last=new Vec3[12];
            Vec3 move=Vec3.ZERO;
            int warned=0;
            try {
                if(mode==3) {
                    BlockPos c=p.blockPosition().above();
                    for(var cell:BlockPos.betweenClosed(c.offset(-3,-3,-3),c.offset(3,3,3))) {
                        if(cell.distManhattan(c)==0 || Math.max(Math.abs(cell.getX()-c.getX()),Math.max(
                                Math.abs(cell.getY()-c.getY()),Math.abs(cell.getZ()-c.getZ())))!=3) continue;
                        shell.put(cell.immutable(),h.getLevel().getBlockState(cell));
                        h.getLevel().setBlock(cell,Blocks.GLASS.defaultBlockState(),2);
                    }
                }
                for(int n=0;n<260 && k.cast!=null;n++) {
                    int t=k.cast.t;
                    if(mode==1 && t<AerialCast.duration(id)) p.setPos(p.position().add(.25,.11,-.16));
                    if(turn>0) { p.setPos(p.position().add(move)); turn--; }
                    var frame=tick(k,p);
                    tracks.observe(h,k,frame);
                    for(var s:frame.shapes()) {
                        if(s.kind()==Fx.Kind.HUNTER) {
                            int i=s.color()>>>24;
                            Vec3 heading=s.b().subtract(s.a()).normalize();
                            int pair=1<<(2*(i/4)+i%2);
                            if((mode==2 || mode>=4) && s.width()<0 && (warned&pair)==0) {
                                if(id==606 || i%2==0) {
                                    move=Starfall.tangent(heading).scale(.43);
                                    warned|=id==606?3<<(2*(i/4)):pair;
                                } else {
                                    // On the second warning bank back into a climb
                                    // or dive. Mode 6 deliberately keeps coasting.
                                    if(mode!=6) move=move.reverse().add(0,mode==4?0:mode==5?-.43:.43,0)
                                            .normalize().scale(.43);
                                    warned|=pair;
                                }
                                turn=12;
                            }
                            if(s.width()==1) shots++;
                            if(last[i]!=null && last[i].dot(heading)<.995 && s.width()>0) changed=true;
                            if(s.width()<0 && last[i]!=null && last[i].lengthSqr()>2 && heading.lengthSqr()>.9)
                                h.assertTrue(last[i].normalize().dot(heading)>.9999,"Red lance reacquired target");
                            last[i]=s.width()<0?heading.scale(2):heading;
                        }
                        if(s.kind()==Fx.Kind.HUNTER_ALERT && s.width()<0) {
                            alerts++;
                        }
                    }
                    if(t<20) h.assertTrue(p.total==0,"No time to dodge");
                    h.assertTrue(frame.shapes().size()<Fx.MAX_SHAPES,"Dropped a missile packet");
                }
                h.assertTrue(changed && shots==(id==606?6:12) && k.cast==null && k.recovery==60,
                        "Missing trajectory or failed return "+id+" "+mode);
                float max=(id==606?54:66)*KnightConfig.DAMAGE.get().floatValue();
                boolean exposed=mode<2 || mode==6;
                if(p.total>max || (exposed?p.total<=0:p.total!=0) || mode==0 && (p.total!=max || alerts==0))
                    failures.add("Hunter damage "+id+" mode "+mode+" got "+p.total);
                float attackDamage=p.total;
                // Exercise the handoff into an unrelated attack on a clean dodge.
                // The other routes keep the rider idle to isolate delayed damage.
                k.recovery=mode==2?1:500;
                k.forced=id+2;
                boolean crossed=false;
                for(int n=0;n<480 && tracks.live!=0;n++) {
                    var frame=tick(k,p);
                    tracks.observe(h,k,frame);
                    if(k.cast!=null && k.cast.id==id+2 && tracks.live!=0) crossed=true;
                }
                h.assertTrue(tracks.live==0 && tracks.exits+tracks.impacts==shots,"Incomplete missile lifetime");
                if(!exposed) h.assertTrue(tracks.exits==shots && tracks.longest>60,"Unhit missile expired in bounds");
                if(mode==2) h.assertTrue(crossed,"No outgoing missile survived into the next cast");
                if(mode==3) h.assertTrue(tracks.spent!=0 && p.total==0,"Cover failed to neutralize the missiles");
                com.mojang.logging.LogUtils.getLogger().info("Hunter {} route {} shots {} impacts {} exits {} max age {} red {} damage {}",
                        id,new String[]{"hover","straight","climb","cover","flip","dive","coast"}[mode],shots,tracks.impacts,tracks.exits,tracks.longest,alerts,attackDamage);
                for(var at:shell.keySet()) h.assertTrue(h.getLevel().getBlockState(at).is(Blocks.GLASS),"Cover damaged");
            } finally {
                shell.forEach((pos,state)->h.getLevel().setBlock(pos,state,2));
                k.discard(); Fx.take(p);
            }
        }
        h.assertTrue(failures.isEmpty(),failures.toString());
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void rareRoutes(GameTestHelper h) {
        for(int id:new int[]{710,711}) for(boolean fly:new boolean[]{false,true}) {
            var p=new EncounterTests.Pilot(h);
            var k=start(h,p,id);
            int changes=0;
            Vec3 goal=null;
            try {
                for(int i=0;i<260 && k.cast!=null;i++) {
                    if(fly && goal!=null) {
                        Vec3 delta=goal.subtract(p.getBoundingBox().getCenter());
                        p.setPos(p.position().add(delta.normalize().scale(Math.min(.32*AerialCast.rate(id),delta.length()))));
                    }
                    for(var s:tick(k,p).shapes()) if(s.kind()==Fx.Kind.SKY_GATE) {
                        if(!s.b().equals(goal)) changes++;
                        goal=s.b();
                    }
                }
                com.mojang.logging.LogUtils.getLogger().info("Rare {} route {} gates {} damage {}",id,fly?"turn":"hover",changes,p.total);
                float expected=fly?0:(id==710?96:100)*KnightConfig.DAMAGE.get().floatValue();
                h.assertTrue(k.cast==null && changes==(id==710?4:5) && p.total==expected,"Rare gate failure "+id+" "+p.total);
            } finally { k.discard(); Fx.take(p); }
        }
        h.succeed();
    }
}
