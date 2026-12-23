package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class OutboundTests {
    @GameTest(template="arena",batch="castle_air")
    public static void farSideOfCastle(GameTestHelper h) {
        Vec3 center=h.absoluteVec(new Vec3(12.5,130,12.5));
        var p=new EncounterTests.Pilot(h);
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(new TowerArena(h.getLevel(),center,10,false),703);
        p.setPos(center);
        h.assertTrue(k.join(p),"Could not join");
        try {
            Vec3 hub=p.getBoundingBox().getCenter(), door=hub.add(0,7,0);
            var bounds=k.arena.flight.bounds();
            var layer=new Outbound(bounds,hub,door,Outbound.key(703,0,0));
            double rate=AerialCast.rate(703);
            var ray=layer.shots.stream().filter(s->s.exit()*rate>120).findFirst().orElseThrow();
            p.setPos(p.position().add(ray.step().scale(104/rate)));
            var cast=new AerialCast(k,703);
            cast.freeShell(p,hub,door,true,0,34,18);
            k.cast=new AerialCast(k,706);
            int age=0;
            while(k.airborne.active() && age<420) {
                k.airborne.tick();
                var frame=Fx.take(p);
                age++;
                h.assertTrue(frame.shapes().size()==1 && frame.shapes().get(0).kind()==Fx.Kind.OUTBOUND
                        && frame.shapes().get(0).width()==age,"Lost flight "+age);
                if(age*rate<99) h.assertTrue(p.total==0,"Premature impact");
            }
            h.assertTrue(age==layer.last && !k.airborne.active() && p.total==18*KnightConfig.DAMAGE.get().floatValue(),
                    "Flight cut short, missed or double hit "+age+" "+p.total);
            com.mojang.logging.LogUtils.getLogger().info("Outbound shell: late contact {} blocks away, damage {}, last exit tick {}",
                    Math.round(ray.step().length()*104/rate),p.total,age);
        } finally { k.discard(); Fx.take(p); }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void sixExitPlanes(GameTestHelper h) {
        var box=new AABB(-260,-88,-81,515,190,120);
        Vec3 a=new Vec3(1,1,1), b=new Vec3(4,2,3);
        for(int id:new int[]{601,602,603,604,607,608,701,702,703,704,707,708,710,711}) {
            var volley=new Outbound(box,a,b,Outbound.key(id,0,id==711?31:0));
            h.assertTrue(!volley.shots.isEmpty(),"Empty flight "+id);
            for(var s:volley.shots) {
                var edge=s.point(s.exit());
                h.assertTrue(box.inflate(.00001).contains(edge) && !box.deflate(.00001).contains(edge)
                        && box.contains(s.point(s.exit()-.0001)) && !box.contains(s.point(s.exit()+.0001)),
                        "Failed boundary intersection "+id+" "+edge);
            }
        }
        h.succeed();
    }
}
