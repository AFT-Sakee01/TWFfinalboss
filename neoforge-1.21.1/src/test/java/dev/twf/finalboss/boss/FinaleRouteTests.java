package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class FinaleRouteTests {
    private record Hit(int age,float damage) {}
    private static final class Pilot extends FakePlayer {
        final List<Hit> hits=new ArrayList<>();
        float total;
        int age;

        Pilot(GameTestHelper h,Vec3 roof) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),"FinaleRoute"));
            setPos(roof);
            setOnGround(true);
        }

        @Override public boolean hurt(DamageSource source,float amount) {
            hits.add(new Hit(age,amount));
            total+=amount;
            return true;
        }

        Vec3 body() { return getBoundingBox().getCenter(); }
        void flyTowards(Vec3 target,double speed) {
            Vec3 delta=target.subtract(body());
            if(delta.length()>speed) delta=delta.normalize().scale(speed);
            setPos(position().add(delta));
        }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finalePilotCanFollowTheGates(GameTestHelper h) {
        fly(h,24,0,.45);
        fly(h,36,0,.45);
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleAllowsReactionTime(GameTestHelper h) {
        fly(h,24,5,.4);
        fly(h,36,5,.4);
        // In the client recording an aurora crossed the pilot five ticks
        // after the final clock lock, before the pilot could enter the lane.
        fly(h,11,5,.4);
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleRewardsFastOrbit(GameTestHelper h) {
        int center=orbit(h,12,0);
        int stay=orbit(h,50,0);
        int slow=orbit(h,50,.31);
        int quick=orbit(h,50,OuterFlight.SPEED);
        int reverse=orbit(h,50,-OuterFlight.SPEED);
        h.assertTrue(center>=35 && stay>=17 && slow>=13,"Too little pressure on the central or hovering pilot");
        h.assertTrue(quick<=5 && reverse<=5 && 3*Math.max(quick,reverse)<slow,
                "A fast, banking flight must evade the bulk of the volley");
        h.succeed();
    }

    private static int orbit(GameTestHelper h,double radius,double speed) {
        Vec3 roof=h.absoluteVec(new Vec3(10.5,126,10.5));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        var p=new Pilot(h,roof);
        int darts=0;
        try {
            k.prepare(new TowerArena(h.getLevel(),roof,10,true),0);
            h.assertTrue(k.join(p),"Failed to add orbit pilot");
            k.countdown=0;
            k.rotation.enter(5);
            k.setHealth(20);
            k.fixed(p,99999);
            p.setOnGround(false);
            for(int age=-40;age<600;age++) {
                p.age=age;
                Vec3 pos=speed==0?new Vec3(0,radius<20?3:32,radius):OuterFlight.offset(age,radius,speed);
                p.setPos(roof.add(pos));
                p.setYRot(180);
                k.tickCount++;
                k.tick();
                var frame=Fx.take(p);
                if(frame.shapes().stream().anyMatch(shape->shape.kind()==Fx.Kind.LAST_DART)) darts++;
                h.assertTrue(frame.shapes().size()<Fx.MAX_SHAPES,"Pursuit overran packet");
            }
            LogUtils.getLogger().info("Crystal orbit radius={} speed={} hits={} damage={} dartFrames={} contacts={}",
                    radius,speed,p.hits.size(),p.total,darts,p.hits.size()<10?p.hits:"-");
            h.assertTrue(darts>480 && !k.isAlive(),"Missing pursuit or flight did not finish");
            LootChecks.chest(h,k.arena,1);
            return p.hits.size();
        } finally {
            k.discard();
            LootChecks.clear(k.arena);
            Fx.take(p);
        }
    }

    private static void fly(GameTestHelper h,int altitude,int reaction,double speed) {
        Vec3 roof=h.absoluteVec(new Vec3(10.5,126,10.5)), crown=roof.add(0,2,0);
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        var p=new Pilot(h,roof);
        try {
            k.prepare(new TowerArena(h.getLevel(),roof,10,true),0);
            h.assertTrue(k.join(p),"Could not admit the route pilot");
            k.countdown=0;
            k.rotation.enter(5);
            k.setHealth(20);
            k.fixed(p,99999);
            p.setPos(roof.add(80,altitude,0));
            p.setOnGround(false);
            p.setYRot(altitude==11?180:0);
            Vec3 previous=p.body(), target=previous;
            LastChorus isolated=null;
            List<Hit> combo=new ArrayList<>();
            List<Integer> rain=new ArrayList<>();
            int gates=0, moveAt=0;
            for(int age=-40;age<600;age++) {
                h.assertTrue(k.inFinale() && k.finaleAge()==age,"Finale stopped at "+age);
                p.age=age;
                Vec3 now=p.body();
                if(age>=0) {
                    // Replay the same flight without immunity or ambient auroras. Its effects
                    // must never steer the pilot, so drain them before the real server tick.
                    var beat=LastChorus.at(age);
                    int t=age-beat.start();
                    if(t==0) isolated=new LastChorus(k,p,crown,beat,now.subtract(previous));
                    int damage=isolated.step(t,previous,now);
                    Fx.take(p);
                    if(damage>0) combo.add(new Hit(age,damage));
                    if(!isolated.sheltered(now,t) && LastSky.hit(previous,now,crown,age)) rain.add(age);
                }
                previous=now;
                k.tickCount++;
                k.tick();
                var frame=Fx.take(p);
                // Bait the initial feather trace, then climb before the horses cross.
                if(age==11+reaction) target=now.add(0,4,0);
                for(var shape:frame.shapes()) if(shape.kind()==Fx.Kind.SKY_GATE) {
                    if(target.distanceToSqr(shape.b())>.0001) {
                        h.assertTrue(now.distanceToSqr(target)<.0001,"Missed previous gate at "+age);
                        gates++;
                        moveAt=age+reaction;
                        target=shape.b();
                    }
                }
                if(age>=moveAt && age<599) p.flyTowards(target,speed);
            }
            LogUtils.getLogger().info("Outer stop gates={} height={} reaction={} speed={} hits={} damage={} isolatedCombo={}",
                    gates,altitude,reaction,speed,p.hits.size(),p.total,combo);
            h.assertTrue(gates==8 && previous.distanceToSqr(target)<.0001,"Incomplete route through "+gates+" gates");
            h.assertTrue(combo.isEmpty(),"The marked route took combo damage "+combo);
            // The old pause-in-place strategy can still clear the linear
            // combination in isolation, but lingering in an opening draws tracking fire.
            h.assertTrue(p.hits.size()>=10,"Pausing at each old opening evaded the physical barrage "+p.hits);
            h.assertTrue(!k.isAlive(),"Route did not finish the encounter");
            LootChecks.chest(h,k.arena,1);
        } finally {
            k.discard();
            LootChecks.clear(k.arena);
            Fx.take(p);
        }
    }
}
