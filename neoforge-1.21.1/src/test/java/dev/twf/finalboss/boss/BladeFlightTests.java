package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class BladeFlightTests {
    @GameTest(template="arena",batch="castle_air")
    public static void releasedBlades(GameTestHelper h) {
        for(int id:new int[]{602,702}) {
            boolean clock=id==702;
            var p=new EncounterTests.Pilot(h);
            var boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            Vec3 start=h.absoluteVec(new Vec3(10.5,130,10.5));
            boss.prepare(new TowerArena(h.getLevel(),start,10,false),id);
            p.setPos(start);
            h.assertTrue(boss.join(p),"Unable to admit pilot");
            try {
                var cast=new AerialCast(boss,id);
                var sky=boss.arena.flight;
                Vec3 hub=p.getBoundingBox().getCenter();
                cast.tick(); // fix the original lock, then place a pilot outside the initial attack
                p.setPos(start.add(clock?new Vec3(86,33,0):new Vec3(80,0,68)));
                for(cast.t=clock?60:58;cast.t<=(clock?65:58);cast.t++) {
                    boss.airborne.tick();
                    cast.tick();
                    Fx.take(p);
                }
                h.assertTrue(p.total==0 && boss.airborne.active(),"No continuation or early contact "+id);
                int age=0, lastBlade=0;
                while(boss.airborne.active() && age<400) {
                    age++;
                    boss.airborne.tick();
                    var shapes=Fx.take(p).shapes();
                    if(age==1) h.assertTrue(shapes.stream().anyMatch(s->s.kind()==Fx.Kind.OUTBOUND)
                            && shapes.stream().filter(s->s.kind()==Fx.Kind.SKY_BLADE).count()==(clock?4:1),
                            "Missing wing or broken hands "+id);
                    for(var s:shapes) if(s.kind()==Fx.Kind.SKY_BLADE) {
                        lastBlade=age;
                        h.assertTrue(sky.contains(s.a(),1e-6) && sky.contains(s.b(),1e-6),"Blade overshot castle");
                        if(clock) h.assertTrue(s.a().distanceTo(hub)>1.7*(age-1),"Axle still closed");
                    }
                }
                h.assertTrue(!boss.airborne.active() && lastBlade>45,"Cut off early or never left castle "+id);
                float expected=(clock?22:20)*KnightConfig.DAMAGE.get().floatValue();
                h.assertTrue(p.total==expected,"Missed distant pilot or hit twice "+id+" "+p.total);
            } finally { boss.discard(); Fx.take(p); }
        }
        h.succeed();
    }
}
