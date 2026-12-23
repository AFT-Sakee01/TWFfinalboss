package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.EncounterTests.expectedDamage;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class DenseWallTests {
    private static final class Walker extends FakePlayer {
        int hits;
        float total;
        Walker(GameTestHelper h,String name,Vec3 p) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(p);
            setOnGround(true);
        }
        @Override public boolean hurt(DamageSource src,float amount) {
            hits++;
            total+=amount;
            return true;
        }
    }

    private static final class Outside extends Cow {
        int hits;
        float total;
        Outside(GameTestHelper h,Vec3 p) {
            super(EntityType.COW,h.getLevel());
            setPos(p);
        }
        @Override public boolean hurt(DamageSource src,float amount) {
            hits++;
            total+=amount;
            return true;
        }
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void staggeredWallRoutes(GameTestHelper h) {
        for (int r=9;r<=24;r++) {
            double[] front=PatternGeometry.gaps(r), rear=PatternGeometry.trailingGaps(r,front);
            if (r<20) {
                h.assertTrue(rear.length==0,"Extra barrage on small roof "+r);
                continue;
            }
            h.assertTrue(rear.length==front.length-1,"Missing staggered gates "+r);
            for (double a:front) for (double b:rear)
                h.assertTrue(Math.abs(a-b)>3.5,"Common stationary lane "+r);
        }
        for (int id:new int[]{1,101,2}) exercise(h,id);
        h.succeed();
    }

    private static double step(int age) {
        return 1.6+Math.max(0,Math.min(2.6,age*.2));
    }

    private static void exercise(GameTestHelper h,int id) {
        var level=h.getLevel();
        Vec3 c=h.absoluteVec(new Vec3(12.5,74,12.5));
        var k=KnightRegistry.KNIGHT.get().create(level);
        var walker=new Walker(h,"Step",c);
        var camper=new Walker(h,"FirstGap",c);
        var exposed=new Walker(h,"DoubleLane",c.add(2.8,0,2.8));
        boolean low=id==2;
        int turns=id==101?2:1, pass=id==101?49:70, ticks=low?140:turns*pass, rows=0;
        try {
            k.prepare(new TowerArena(level,c,24,false),id);
            h.assertTrue(k.join(walker) && k.join(camper) && k.join(exposed),"Cannot start "+id);
            k.countdown=0;
            for (int t=0;t<ticks;t++) {
                // No sprint, jump or teleport. Move sideways after the first front has passed.
                walker.setPos(id==101?c.add(step(t-28),0,step(t-75)):c.add(1.6,0,1.6));
                k.tickCount++;
                k.tick();
                var frame=Fx.take(walker);
                Fx.take(camper);
                Fx.take(exposed);
                int segments=0;
                for (var shot:frame.paths()) if (shot.kind()==(low?Fx.Cue.HOOF:Fx.Cue.VOLLEY)) {
                    segments++;
                    int release=t%pass+(low?shot.duration()-92:SpearFlight.release(shot));
                    int expected=low?30:id==1?40:(rows%2==0?19:34);
                    h.assertTrue(release==expected && release>t%pass,"Wrong rack release "+id+" at "+t);
                }
                if (segments>0) {
                    h.assertTrue(segments==(rows%2==0?6:5),"Wrong staggered rack geometry "+id);
                    rows++;
                }
                if (t==(low?85:id==1?60:33))
                    h.assertTrue(camper.hits==0 && exposed.hits==1,"First formation changed "+id);
            }
            h.assertTrue(k.cast==null && rows==(id==101?4:1),"Wrong duration or row count "+id);
            h.assertTrue(walker.hits==0,"Walking route blocked "+id);
            h.assertTrue(camper.hits==(id==101?2:0),"Wrong stationary gap safety "+id);
            h.assertTrue(exposed.hits==turns && exposed.total==expectedDamage(low?16:20)*turns,
                    "Damage stacked within a direction "+id);
        } finally {
            k.discard();
            Fx.take(walker);
            Fx.take(camper);
            Fx.take(exposed);
        }
    }

    @GameTest(template="arena",batch="outer_volley")
    public static void staggeredOverrunSharesHits(GameTestHelper h) {
        // The live probes beyond the south edge stay in the loaded arena chunk.
        Vec3 c=h.absoluteVec(new Vec3(12.5,91,-13.5));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        var lead=new Walker(h,"OuterLead",c);
        var both=new Outside(h,c.add(2.8,.48,26));
        var late=new Outside(h,c.add(0,.48,26));
        try {
            k.prepare(new TowerArena(h.getLevel(),c,24,false),101);
            h.assertTrue(k.join(lead) && h.getLevel().addFreshEntity(both)
                    && h.getLevel().addFreshEntity(late),"Missing overrun probes");
            k.countdown=0;
            for (int t=0;t<68;t++) {
                k.tickCount++;
                k.tick();
                Fx.take(lead);
                if (t==44) h.assertTrue(both.hits==1 && late.hits==0,"First overrun missed or closed the gap");
            }
            h.assertTrue(both.hits==1 && late.hits==1 && both.total==100 && late.total==100,
                    "Staggered overrun duplicated damage or lost the rear row");
            // The second direction has already formed its own rack. Retire probes before it fires.
            both.discard();
            late.discard();
            for (int t=68;t<119;t++) {
                k.tickCount++;
                k.tick();
                Fx.take(lead);
            }
            h.assertTrue(k.spears.isEmpty(),"Stale overrun");
        } finally {
            both.discard();
            late.discard();
            k.discard();
            Fx.take(lead);
        }
        h.succeed();
    }
}
