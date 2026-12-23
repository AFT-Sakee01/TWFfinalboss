package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.EncounterTests.expectedDamage;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static java.lang.Math.*;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class DenseBarrageTests {
    private static final class Target extends FakePlayer {
        float loss;
        Target(GameTestHelper h,String name,Vec3 center) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(center); setOnGround(true);
        }
        @Override public boolean hurt(DamageSource hit,float damage) {
            loss+=damage;
            return true;
        }
    }
    private static final class Scene implements AutoCloseable {
        final ApocalypseKnight boss;
        final Target lead,idle,walker;
        final Vec3 c;
        final GameTestHelper helper;
        Scene(GameTestHelper h,int skill) {
            helper=h;
            c=h.absoluteVec(new Vec3(10.5,46,10.5));
            lead=new Target(h,"Aim",c);
            walker=new Target(h,"Walk",c);
            idle=new Target(h,"Stay",c);
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(new TowerArena(h.getLevel(),c,24,true),skill);
            h.assertTrue(boss.join(lead) && boss.join(walker) && boss.join(idle),"Barrage admission");
            boss.countdown=0;
            boss.cast=new RangedCast(boss,skill);
        }
        Vec3 ring(double angle) { return c.add(9*cos(angle),0,9*sin(angle)); }
        Fx.Frame step(int t,Vec3 next) {
            if(t>0) helper.assertTrue(walker.position().distanceTo(next)<=.216,"Faster than a walk at "+t);
            walker.setPos(next);
            boss.tickCount++;
            boss.tick();
            Fx.take(walker); Fx.take(idle);
            return Fx.take(lead);
        }
        @Override public void close() {
            boss.discard();
            Fx.take(lead); Fx.take(walker); Fx.take(idle);
        }
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void starCorridor(GameTestHelper h) {
        try(var s=new Scene(h,305)) {
            h.assertTrue(RangedCast.starLanes(24)==24 && RangedCast.STAR_WAVES==37,"Star budget");
            s.idle.setPos(s.ring(0));
            // A ray goes through r=9 after 18 ticks. Follow the middle of two neighbouring rays.
            double speed=(2*PI/19-2*PI/24)/3;
            for(int t=0;t<=191;t++) {
                var frame=s.step(t,s.ring(PI/24+(54-abs(t-82.5))*speed));
                h.assertTrue(frame.shapes().stream().filter(f->f.kind()==Fx.Kind.SPIRAL).count()==(t>=10?1:0),
                        "Unexpected star emitter count at "+t);
                if(t<=10) h.assertTrue(s.lead.loss==expectedDamage(t==10?14:0),"Star hub onset at "+t);
            }
            h.assertTrue(s.walker.loss==0 && s.idle.loss==expectedDamage(42) && s.lead.loss==expectedDamage(42),
                    "Star corridor or cap: walker="+s.walker.loss+" idle="+s.idle.loss+" hub="+s.lead.loss);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void delayedShards(GameTestHelper h) {
        try(var s=new Scene(h,306)) {
            s.idle.setPos(s.ring(PI/24));
            int bursts=0, locks=0;
            for(int t=0;t<=224;t++) {
                // One step across the wake of the gold ring avoids the second purple ring.
                double u=min(1,max(0,((t%53)-44)/6.));
                if(t%53<6 && t>=53) u=1-(t%53+1)/6.;
                var frame=s.step(t,s.ring(PI/24*(1-u)));
                for(var path:frame.paths()) if(path.kind()==Fx.Cue.SHELL) {
                    Target aimed=switch(locks) { case 0 -> s.lead; case 1 -> s.walker; default -> s.idle; };
                    h.assertTrue(t==locks*53 && path.to().distanceTo(s.boss.aim.predict(aimed,7,-.5).add(0,.48,0))<.001,
                            "Shell did not rotate to "+aimed.getScoreboardName());
                    locks++;
                }
                for(var f:frame.shapes()) if(f.kind()==Fx.Kind.FAN && f.width()==0) {
                    h.assertTrue((f.color()&255)==24,"Shell lost shards");
                    bursts++;
                }
                if(t==50) h.assertTrue(s.idle.loss==0,"Echo fired early");
                if(t==51) h.assertTrue(s.idle.loss==expectedDamage(16) && s.walker.loss==0 && s.lead.loss==expectedDamage(40),"Missing echo in the original gap");
            }
            h.assertTrue(bursts==6 && locks==3 && s.walker.loss==expectedDamage(80) && s.idle.loss==expectedDamage(96) && s.lead.loss==expectedDamage(72),
                    "Shells="+bursts+" walker="+s.walker.loss+" idle="+s.idle.loss+" hub="+s.lead.loss);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void prismPilotLeavesTimeToStep(GameTestHelper h) {
        try(var s=new Scene(h,303)) {
            Vec3 step=s.c.add(1.6,0,0), reply=s.c.add(.6,0,-1.8);
            for(int t=0;t<=50;t++) {
                // Start each sidestep only after the complete pilot line is visible.
                Vec3 feet=t<30?s.c.lerp(step,min(1,max(0,(t-10)/8.)))
                        :step.lerp(reply,min(1,max(0,(t-40)/10.)));
                var frame=s.step(t,feet);
                if(t==10 || t==40) {
                    var panel=frame.shapes().stream().filter(p->p.kind()==Fx.Kind.PRISM).findFirst().orElseThrow();
                    h.assertTrue(panel.b().distanceTo(t==10?s.c:step)<.001,"Prism moved its lock "+t);
                }
                h.assertTrue(s.walker.loss==0 && s.lead.loss==expectedDamage(t<20?0:t<50?18:40),"Prism damage at "+t);
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void jumpOverHoofQuake(GameTestHelper h) {
        try(var s=new Scene(h,304)) {
            Vec3 tile=s.c.add(0,0,-23+7.8);
            s.idle.setPos(tile);
            for(int t=0;t<=32;t++) {
                var frame=s.step(t,tile.add(0,.2*max(0,4-abs(t-28)),0));
                if(t<28) h.assertTrue(s.idle.loss==0,"Hit before the crest");
                if(t==28) h.assertTrue(frame.shapes().stream().anyMatch(q->q.kind()==Fx.Kind.QUAKE
                        && q.width()==13 && q.color()==24 && abs(q.a().distanceTo(tile)-7.8)<.001),
                        "Shock front and landing are out of sync");
            }
            h.assertTrue(s.idle.loss==expectedDamage(20) && s.walker.loss==0,"Feet above the crest must be safe");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void lastRicochetSplits(GameTestHelper h) {
        try(var s=new Scene(h,304)) {
            int forks=0;
            for(int t=0;t<=115;t++) {
                boolean second=t>=63;
                int age=t-(second?95:47);
                Vec3 back=second?new Vec3(-1,0,0):new Vec3(0,0,-1);
                Vec3 pos=s.c.subtract(back.scale(23));
                // Jump the advancing rim, then touch down on the seam before it vents.
                double d=2*sqrt(2);
                Vec3 tile=pos.add(second?-d:d,0,second?d:-d);
                s.idle.setPos(tile.add(0,.2*max(0,4-abs(age-8)),0));
                var frame=s.step(t,s.c);
                for(var q:frame.shapes()) if(q.kind()==Fx.Kind.QUAKE && q.width()==0) {
                    int fork=q.color()>>>8;
                    h.assertTrue((fork!=0)==(t==47 || t==95),"Fork on the wrong hop "+t);
                    if(fork==0) continue;
                    forks++;
                    h.assertTrue(q.a().distanceTo(pos)<.001 && (q.color()&255)==24,"Fork origin");
                    for(int sign:new int[]{-1,1}) {
                        Vec3 p=pos.add(HoofQuake.branch(fork,sign).scale(4));
                        h.assertTrue(HoofQuake.hits(p,pos,24,12,fork)
                                && !HoofQuake.hits(p,pos,24,12)
                                && !HoofQuake.hits(p.add(0,.49,0),pos,24,12,fork)
                                && !HoofQuake.hits(p,pos,24,14,fork),"Fork jump or lifetime");
                    }
                    h.assertTrue(!HoofQuake.hits(pos.add(back.scale(4)),pos,24,12,fork),"No central escape");
                }
                h.assertTrue(s.idle.loss==expectedDamage(t<59?0:t<107?20:40),"Crack timing / shared damage cap at "+t);
            }
            h.assertTrue(forks==2 && s.lead.loss==expectedDamage(40) && s.walker.loss==expectedDamage(40)
                    && RangedCast.bounceEnd(24)==115,"Ricochet pass count or cap");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void extraLanesHit(GameTestHelper h) {
        try(var s=new Scene(h,302)) {
            int rows=0, arrows=0;
            for(int t=0;t<=ArrowBloom.RELEASE+ArrowBloom.life(24);t++) {
                var frame=s.step(t,s.c.add(0,0,5.6));
                for(var f:frame.shapes()) if(f.kind()==Fx.Kind.FEATHERS && f.width()==0) {
                    h.assertTrue(t==36,"Staggered first-phase release");
                    rows++;
                    arrows+=1+2*(f.color()>>>8);
                    if(rows==1) {
                        Vec3 base=PatternGeometry.direction(f.a(),f.b());
                        s.idle.setPos(f.a().add(ArrowBloom.ray(base,24,1).scale(14)).add(0,-1.1,0));
                    }
                }
                if(t==43) h.assertTrue(s.idle.loss==0,"Side dart hit early");
                if(t==44) h.assertTrue(s.idle.loss==expectedDamage(12),"Visible side dart failed to hit");
            }
            h.assertTrue(rows==3 && arrows==9 && s.idle.loss==expectedDamage(12) && s.lead.loss==expectedDamage(12) && s.walker.loss==expectedDamage(12),
                    "Fans="+rows+" arrows="+arrows+" damage="+s.idle.loss);
        }
        try(var s=new Scene(h,301)) {
            s.idle.setPos(s.c.add(8.4,0,0));
            int waves=0;
            for(int t=0;t<=61;t++) {
                var frame=s.step(t,s.c.add(min(4.2,.21*max(0,t-20)),0,0));
                waves+=frame.paths().stream().filter(p->p.kind()==Fx.Cue.WAVE).count();
                if(t==43) h.assertTrue(s.idle.loss==0,"Crescent arrived early");
                if(t==44) h.assertTrue(s.idle.loss==expectedDamage(16),"Side crescent missed");
            }
            h.assertTrue(waves==1 && s.walker.loss==0 && s.lead.loss==expectedDamage(16) && s.idle.loss==expectedDamage(16),"No walkable single crescent crossing");
        }
        h.succeed();
    }
}
