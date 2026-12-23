package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class HaloFeatherGameTests {
    private enum Route { STILL, GATE, STRAIGHT, CLIMB, SIDE }
    private static void run(GameTestHelper h,int id,Route route,int damage) {
        var p=new EncounterTests.Pilot(h);
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        Vec3 base=h.absoluteVec(new Vec3(10.5,130,10.5));
        p.setPos(base);
        k.prepare(new TowerArena(h.getLevel(),base,10,false),id);
        h.assertTrue(k.join(p),"Missing pilot");
        k.countdown=0;
        boolean enhanced=id>=700, halo=id%100==7;
        int period=enhanced?36:halo?46:48;
        int first=enhanced?23:28, freeze=enhanced?12:16;
        int maxEffects=0,gates=0,firstHit=-1;
        Vec3 gate=null;
        try {
            for(int j=0;j<330;j++) {
                int t=k.cast==null?-1:k.cast.t;
                if(t>=0 && t<AerialCast.duration(id)) {
                    if(route==Route.GATE && gate!=null) {
                        Vec3 d=gate.subtract(p.getBoundingBox().getCenter());
                        p.setPos(p.position().add(d.normalize().scale(Math.min(.32,d.length()))));
                    } else if(route==Route.STRAIGHT || route==Route.CLIMB || route==Route.SIDE) {
                        int n=t%period;
                        Vec3 d=route==Route.STRAIGHT || n<=freeze?new Vec3(.3,0,0)
                                :route==Route.CLIMB?new Vec3(0,.3,0):new Vec3(0,0,.3);
                        p.setPos(p.position().add(d));
                    }
                }
                k.tickCount++;
                k.tick();
                var frame=Fx.take(p);
                if(k.cast==null) {
                    if(t>=0) break;
                    continue;
                }
                h.assertTrue(k.cast instanceof AerialCast && k.cast.id==id,"Wrong opening cast "+id);
                int tick=k.cast.t-1;
                maxEffects=Math.max(maxEffects,frame.shapes().size());
                h.assertTrue(maxEffects<=130,"FX budget "+maxEffects+" for "+id+" at "+tick);
                if(tick%period==0) for(var s:frame.shapes()) {
                    if(s.kind()==Fx.Kind.SKY_GATE) {
                        gate=s.b();
                        h.assertTrue(Math.abs(gate.y-s.a().y)>2.5 && gate.subtract(s.a()).horizontalDistance()>2.5,
                                "Flat or vertical aperture in open air "+id);
                        gates++;
                    }
                }
                if(p.total>0 && firstHit<0) firstHit=tick;
                if(tick<(halo?(enhanced?18:23):first))
                    h.assertTrue(p.total==0,"Hurt during warning "+id+" at "+tick);
            }
            h.assertTrue(k.cast==null && k.recovery>0 && k.flying(),"Missing aerial recovery "+id);
            h.assertTrue(!halo || gates==(enhanced?4:3),"Missing opening "+id+" gates="+gates);
            // The late arm fires on frame 29, in the same world tick as frame 30.
            if(route==Route.SIDE && enhanced) h.assertTrue(firstHit==30,"Wrong time for late crossing "+firstHit);
            h.assertTrue(Math.abs(p.total-damage*KnightConfig.DAMAGE.get())<.01,
                    id+" "+route+" expected "+damage+" got "+p.total);
            com.mojang.logging.LogUtils.getLogger().info("Halo/feather {} {} damage {} first {} peak shapes {}",
                    id,route,p.total,firstHit,maxEffects);
        } finally { k.discard(); Fx.take(p); }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void bankedRings(GameTestHelper h) {
        run(h,607,Route.STILL,54);
        run(h,607,Route.GATE,0);
        run(h,707,Route.STILL,80);
        run(h,707,Route.GATE,0);
        h.succeed();
    }
    @GameTest(template="arena",batch="castle_air")
    public static void featherTurns(GameTestHelper h) {
        for(int id:new int[]{608,708}) {
            int damage=id==608?54:80;
            run(h,id,Route.STILL,damage);
            run(h,id,Route.STRAIGHT,damage);
            run(h,id,Route.CLIMB,0);
            run(h,id,Route.SIDE,id==608?0:damage);
        }
        h.succeed();
    }
}
