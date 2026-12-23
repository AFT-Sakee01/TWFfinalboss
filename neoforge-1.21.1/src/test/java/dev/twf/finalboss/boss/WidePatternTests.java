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

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class WidePatternTests {
    private static final class Witness extends FakePlayer {
        float damage;
        Witness(GameTestHelper h) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),"StoneRoof"));
        }
        @Override public boolean hurt(DamageSource source,float amount) { damage+=amount; return true; }
    }
    private static final class Fight implements AutoCloseable {
        final ApocalypseKnight knight;
        final Witness p;
        final Vec3 center;
        final PatternCast cast;
        Fight(GameTestHelper h,int id,double x,double z) { this(h,id,16,x,z); }
        Fight(GameTestHelper h,int id,int radius,double x,double z) {
            center=h.absoluteVec(new Vec3(12.5,48,12.5));
            p=new Witness(h);
            stand(x,z);
            knight=KnightRegistry.KNIGHT.get().create(h.getLevel());
            knight.prepare(new TowerArena(h.getLevel(),center,radius,false),id);
            h.assertTrue(knight.join(p),"No trainee");
            knight.countdown=0;
            knight.cast=cast=new PatternCast(knight,id);
        }
        void stand(double x,double z) { p.setPos(center.add(x,0,z)); }
        Fx.Frame tickUntil(int end) {
            Fx.Frame frame=null;
            while(cast.t<end && knight.cast==cast) {
                knight.tickCount++;
                knight.tick();
                frame=Fx.take(p);
            }
            return frame;
        }
        @Override public void close() { knight.discard(); Fx.take(p); }
    }

    @GameTest(template="arena",batch="castle_range")
    public static void openingWallAndShieldAtLip(GameTestHelper h) {
        for(int id:new int[]{1,2}) try(var f=new Fight(h,id,24,24.49,24.49)) {
            int end=id==1?65:122;
            f.tickUntil(end-1);
            h.assertTrue(f.p.damage==0,"Opening wave arrived early "+id);
            f.tickUntil(end);
            h.assertTrue(f.p.damage==expectedDamage(id==1?20:16),"Opening wave missed the lip "+id);
        }
        try(var f=new Fight(h,3,24,0,0)) {
            f.tickUntil(1);
            f.stand(0,7); // Dodge the outbound stroke, stand directly under the returning disc.
            var edge=f.tickUntil(84);
            h.assertTrue(edge.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.ORB
                    && s.a().distanceTo(f.center.add(24,1,0))<.01),"Shield missed its turning point");
            var back=f.tickUntil(114);
            h.assertTrue(back.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.ORB && s.color()==0x6aff93
                    && s.a().distanceTo(f.center.add(0,3.3,7))<.01),"Shield failed to rise above the lane");
            var caught=f.tickUntil(132);
            h.assertTrue(caught.paths().stream().anyMatch(p->p.kind()==Fx.Cue.DRAW
                    && p.duration()==6),"Missing shield catch");
            f.tickUntil(138);
            h.assertTrue(f.p.damage==0 && f.knight.cast==null && f.knight.recovery==80,
                    "Shield recall hit a target or consumed the opening");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void finalPhaseFirstBeat(GameTestHelper h) {
        // Arrange a target on each opening stroke. Check damage rather than the mere presence of a cue.
        for (int id:new int[]{13,14,15,18,108}) try(var f=new Fight(h,id,10,id==18?-10:0,0)) {
            f.tickUntil(1);
            if (id==13) f.stand(-10,0);
            if (id==108) f.stand(6,0);
            f.tickUntil(10);
            h.assertTrue(f.p.damage==0,"Early opening contact "+id);
            f.tickUntil(11);
            int expected=switch(id) {case 13 -> 18; case 14 -> 24; case 15 -> 22; case 18 -> 20; default -> 10;};
            h.assertTrue(f.p.damage==expectedDamage(expected),"No live opening at tick ten "+id);
            if (id==15) {
                f.tickUntil(100);
                h.assertTrue(f.p.damage==expectedDamage(22) && f.knight.cast==null,"Recorded path double-charged or stalled");
            }
        }
        try(var f=new Fight(h,17,0,0)) {
            f.tickUntil(10);
            f.stand(1,0);
            f.tickUntil(11);
            h.assertTrue(f.p.damage==0,"Edict punished movement before lock");
            f.stand(1.6,0);
            f.tickUntil(26);
            h.assertTrue(f.p.damage==expectedDamage(24) && f.knight.cast==null,"Edict ignored a step after lock");
        }
        try(var f=new Fight(h,16,0,0)) {
            f.tickUntil(1);
            f.cast.strike(f.p,0);
            f.stand(4,0);
            f.tickUntil(70);
            h.assertTrue(f.p.damage==0,"A bud could not be cut immediately");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void echoHorseFollowsThenRetraces(GameTestHelper h) {
        for(boolean cross:new boolean[]{true,false}) try(var f=new Fight(h,15,-6,0)) {
            for(int t=0;t<70;t++) {
                f.stand(-6+.2*Math.min(59,t),Math.max(0,t-59)*.22);
                var frame=f.tickUntil(t+1);
                if(t==24) h.assertTrue(frame.paths().stream().anyMatch(p->p.kind()==Fx.Cue.HORSE
                        && p.to().distanceTo(f.center.add(-3.2,0,0))<.01),"Horse failed to follow the delayed track");
            }
            h.assertTrue(f.p.damage==0,"Straight running did not outrun pursuit");
            if(cross) f.stand(4,0);
            f.tickUntil(100);
            h.assertTrue(f.p.damage==expectedDamage(cross?22:0),"Reverse charge failed to respect the recorded trail");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void fastClockAndSpearsAtLip(GameTestHelper h) {
        h.assertTrue(PatternGeometry.clockSweep(10)==40 && PatternGeometry.clockSweep(24)==64,
                "Clock sweep changed duration");
        // The outer half-tile must be covered even on the diagonal sweep.
        for(int tick=10;tick<=73;tick++) {
            Vec3 a=PatternGeometry.clockArm(24,tick-1), b=PatternGeometry.clockArm(24,tick);
            double theta=(tick-9.5)*Math.PI/128;
            Vec3 p=PatternGeometry.radial(theta,24.49/Math.max(Math.sin(theta),Math.cos(theta)));
            h.assertTrue(PatternGeometry.clockHit(p,a,b) && PatternGeometry.clockHit(p.scale(-1),a,b),
                    "Skipped part of the outer clock sector at "+tick);
        }
        try(var f=new Fight(h,14,24,24.49,24.49)) {
            f.tickUntil(40);
            h.assertTrue(f.p.damage==0,"Diagonal struck before the hand");
            f.tickUntil(42);
            h.assertTrue(f.p.damage==expectedDamage(24),"Swept hand missed the diagonal");
            f.tickUntil(74);
            h.assertTrue(f.p.damage==expectedDamage(24) && f.knight.cast==null,"Clock repeated or did not finish");
        }
        try(var f=new Fight(h,101,24,24.49,24.49)) {
            f.tickUntil(33);
            h.assertTrue(f.p.damage==0,"Spear reached the far edge early");
            f.tickUntil(34);
            h.assertTrue(f.p.damage==expectedDamage(20),"Spear skipped the far edge");
            f.tickUntil(69);
            h.assertTrue(f.p.damage==expectedDamage(40),"Westward salvo missed the near edge");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void outerLanesAndEclipse(GameTestHelper h) {
        double[] gaps=PatternGeometry.gaps(16);
        h.assertTrue(gaps.length==4,"Missing extra gaps");
        for(double x=-16.12;x<=16.12;x+=.01) {
            double nearest=99;
            for(double g:gaps) nearest=Math.min(nearest,Math.abs(x-g));
            h.assertTrue(nearest<=4.121,"Gap too distant at "+x);
        }
        try(var f=new Fight(h,101,16,16)) {
            f.tickUntil(98);
            h.assertTrue(f.p.damage==expectedDamage(40),"Crossed volleys missed the outer corner");
        }
        try(var f=new Fight(h,101,12,-12)) {
            f.tickUntil(98);
            h.assertTrue(f.p.damage==0,"Outer four-block gaps closed");
        }
        try(var f=new Fight(h,108,16,-16)) {
            for(int t=0;t<91;t++) {
                f.stand(16-Math.min(50,t)*.1,-16);
                f.p.setShiftKeyDown(t>50);
                f.tickUntil(t+1);
            }
            h.assertTrue(f.p.damage==0,"Moving and bracing at the outer corner failed");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void wideCrackBellAndRiders(GameTestHelper h) {
        try(var f=new Fight(h,104,15,10)) {
            f.tickUntil(5);
            f.stand(-16,10);
            f.tickUntil(21);
            for(int n=1;n<27;n++) {
                f.knight.tickCount++;
                f.knight.tick();
                var wave=Fx.take(f.p).shapes().stream().filter(v->v.kind()==Fx.Kind.AFTERSHOCK).findFirst().orElseThrow();
                h.assertTrue(wave.width()==n && f.p.damage==0,"Fracture arrived early at "+n);
            }
            f.knight.tickCount++;
            f.knight.tick();
            h.assertTrue(f.p.damage==expectedDamage(20),"Fracture did not reach the opposite edge");
        }
        try(var f=new Fight(h,12,15,-3)) {
            var frame=f.tickUntil(22);
            h.assertTrue(frame.paths().stream().anyMatch(s->s.kind()==Fx.Cue.HOLLOW && s.duration()==69
                    && s.from().distanceTo(s.to())==16),"Outer shock visual and radius disagree");
            f.tickUntil(90);
            h.assertTrue(f.p.damage==0,"Early outer shock");
            f.tickUntil(91);
            h.assertTrue(f.p.damage==expectedDamage(24),"Outer shock did not reach the expanded roof");
        }
        try(var f=new Fight(h,18,16,-16)) {
            f.tickUntil(75);
            h.assertTrue(f.p.damage==expectedDamage(60),"Three charges failed to reach opposite corner");
        }
        try(var f=new Fight(h,18,16,-16)) {
            f.tickUntil(5);
            f.stand(16,-12);
            f.tickUntil(40);
            h.assertTrue(f.p.damage==0,"Charge steered after the tell");
        }
        h.succeed();
    }
}
