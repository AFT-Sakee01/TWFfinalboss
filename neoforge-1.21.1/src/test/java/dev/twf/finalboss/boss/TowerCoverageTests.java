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
public final class TowerCoverageTests {
    private static final class Probe extends FakePlayer {
        float damage;
        Probe(GameTestHelper h,String name,Vec3 feet) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(feet);
            setOnGround(true);
        }
        @Override public boolean hurt(DamageSource source,float amount) {
            damage+=amount;
            return true;
        }
    }

    private static final class Fight implements AutoCloseable {
        final ApocalypseKnight boss;
        final Probe a,b;
        final Vec3 c;
        int frame;
        Fight(GameTestHelper h,int id) {
            // The knight circles outside the 24-block-wide template. Avoid
            // the artificial side walls that NeoForge places around GameTests.
            c=h.absoluteVec(new Vec3(12.5,24,12.5));
            var arena=new TowerArena(h.getLevel(),c,10,true);
            for(int i=1;i<=5;i++) arena.sites[i]=c.add(6,0,0);
            a=new Probe(h,"Lead",c);
            b=new Probe(h,"Second",c);
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(arena,id);
            h.assertTrue(boss.join(a) && boss.join(b),"Admission failed");
            boss.countdown=0;
            // Fix the two roles independently of the UUID ordering of random test profiles.
            boolean coop=id==11 || id==18;
            boss.cast=coop?new CoopCast(boss,id):(id==104 || id==13)?new PatternCast(boss,id):new RangedCast(boss,id);
            frame=coop?-CoopRules.prep(id)-1:-1;
            run(-1);
        }
        void run(int tick) {
            while(frame<tick) {
                int slot=boss.siteOf(b);
                boss.tickCount++;
                boss.tick();
                frame++;
                // Forge's fake connection ignores the server's relay teleport.
                if(slot!=boss.siteOf(b)) b.setPos(boss.site(boss.siteOf(b)));
            }
        }
        @Override public void close() {
            boss.discard();
            Fx.take(a);
            Fx.take(b);
        }
    }

    @GameTest(template="arena",batch="castle_range")
    public static void boltLocksBothEdges(GameTestHelper h) {
        for(int i=0;i<2;i++) {
            try(var f=new Fight(h,302)) {
                int sign=i==0?1:-1;
                f.a.setPos(f.c.add(sign*10.1,0,0));
                f.b.setPos(f.c.add(-sign*10.1,0,0));
                int release=ArrowBloom.RELEASE;
                f.run(release-1);
                Fx.take(f.a);
                f.run(release);
                var dart=Fx.take(f.a).paths().stream().filter(p->p.kind()==Fx.Cue.DART)
                        .findFirst().orElseThrow();
                h.assertTrue(PatternGeometry.segment(f.a.position(),dart.from(),dart.to())<.02,
                        "Bolt visual missed target "+f.a.position()+" at "+release+" via "+dart);
                int delay=(int)Math.ceil((PatternGeometry.distance(f.a.position(),dart.from())-.48)/ArrowBloom.SPEED);
                Vec3 dir=PatternGeometry.direction(dart.from(),dart.to());
                // Probe a point outside the .48 core, away from both adjacent fan rays.
                Vec3 point=dart.from().add(dir.scale(6.2)).add(dir.z*.50,-1.1,-dir.x*.50);
                f.b.setPos(point);
                float before=f.b.damage;
                f.run(release+4);
                h.assertTrue(f.b.damage==before,"Feather radius widened");
                if(delay>4) f.run(release+delay-1);
                h.assertTrue(f.a.damage==0,"Bolt hit before crossing");
                f.run(release+delay);
                h.assertTrue(f.a.damage==expectedDamage(12),"Missed lip");
                f.run(release+32);
                h.assertTrue(f.a.damage==expectedDamage(12),"Duplicate hit");
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void crackMeetsRoundCrater(GameTestHelper h) {
        try(var f=new Fight(h,104)) {
            f.run(PatternGeometry.plungeLock(104)+1);
            f.a.setPos(f.c.add(2.98,0,.70));
            f.b.setPos(f.c.add(2.60,0,2.60));
            f.run(PatternGeometry.plungeImpact(104)+2);
            h.assertTrue(f.a.damage==0 && f.b.damage==0,"Instant fracture on landing");
            f.run(23);
            h.assertTrue(f.a.damage==expectedDamage(20) && f.b.damage==0,"Crack seam or blocked diagonal escape");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void calamityTrailCoversSeam(GameTestHelper h) {
        try(var f=new Fight(h,13)) {
            f.run(0); // Keep the shot centred on Z=0. The first star travels east at 2/3 block per tick.
            f.a.setPos(f.c.add(-6.5,0,.81));
            f.b.setPos(f.c.add(-6.5,0,.83));
            f.run(15);
            h.assertTrue(f.a.damage==0 && f.b.damage==0,"Star arrived before its visual");
            f.run(16);
            h.assertTrue(f.a.damage==expectedDamage(18) && f.b.damage==0,"Star clipped a gap or exceeded its radius");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void rangedTipsSweepBetweenTicks(GameTestHelper h) {
        // Both near misses are slightly outside the radius. Both hits are inside the swept
        // path, but outside the circles centred on the previous and the current positions.
        try(var f=new Fight(h,305)) {
            f.a.setPos(f.c.add(3.875,0,.545));
            f.b.setPos(f.c.add(3.875,0,.555));
            f.run(17);
            h.assertTrue(f.a.damage==0,"Star arrived early");
            f.run(18);
            h.assertTrue(f.a.damage==expectedDamage(14) && f.b.damage==0,"Star sweep or radius");
        }
        try(var f=new Fight(h,306)) {
            f.run(0);
            f.a.setPos(f.c.add(3.825,0,.51));
            f.b.setPos(f.c.add(3.825,0,.54));
            f.run(37);
            h.assertTrue(f.a.damage==0,"Shard arrived early");
            f.run(38);
            h.assertTrue(f.a.damage==expectedDamage(16) && f.b.damage==0,"Shard sweep or radius");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void chargesReachOppositeCorners(GameTestHelper h) {
        for(int sign:new int[]{-1,1}) try(var f=new Fight(h,18)) {
            f.a.setPos(f.c.add(sign*10.1,0,-sign*10.1));
            for(int i=0;i<3;i++) {
                f.run(36+40*i);
                var horse=Fx.take(f.a).paths().stream().filter(p->p.kind()==Fx.Cue.HORSE)
                        .findFirst().orElseThrow();
                h.assertTrue(PatternGeometry.segment(f.a.position(),horse.from(),horse.to())<=1.5,
                        "Charge visual missed a stationary corner");
                h.assertTrue(f.a.damage==expectedDamage(20)*(i+1) && f.b.damage==0,"Corner miss or relay hit");
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void shockwavesUseLocalFootprint(GameTestHelper h) {
        try(var f=new Fight(h,11)) {
            f.run(32);
            f.a.setPos(f.c.add(0,3.25,0));
            f.b.setPos(f.boss.site(5).add(4,0,-1.86));
            f.run(33);
            h.assertTrue(f.a.damage==expectedDamage(20) && f.b.damage==0,"High centre avoided the inner burst");
            f.a.setPos(f.c);
            f.run(58);
            f.a.setPos(f.c.add(0,3.25,0));
            f.b.setPos(f.boss.site(5).add(4,3.25,-1.86));
            f.run(59);
            h.assertTrue(f.a.damage==expectedDamage(20) && f.b.damage==expectedDamage(20),"Outer burst selected the wrong footprint");
        }
        try(var f=new Fight(h,18)) {
            f.run(199);
            float before=f.a.damage;
            f.a.setPos(f.c.add(0,3.25,0));
            f.run(200);
            h.assertTrue(f.a.damage-before==expectedDamage(36),"Central impact treated as a distant shock");
        }
        h.succeed();
    }
}
