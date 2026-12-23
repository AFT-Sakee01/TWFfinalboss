package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class RiftWallTests {
    @GameTest(template="arena",batch="castle_air")
    public static void riftCrossing(GameTestHelper h) {
        for(boolean enhanced:new boolean[]{false,true}) {
            int waves=enhanced?3:2;
            Vec3 last=null;
            for(int i=0;i<waves;i++) {
                var plane=new RiftWall.Plane(enhanced,i);
                if(last!=null) h.assertTrue(Math.abs(plane.normal.dot(last))<.9,"Repeated shear direction");
                last=plane.normal;
                for(double reach:new double[]{4.35,3.15}) for(int sign=0;sign<4;sign++) {
                    Vec3 gap=plane.lateral((sign&1)==0?reach:-reach,(sign&2)==0?reach:-reach);
                    var whips=new RiftWall.Whips(plane,Vec3.ZERO,gap);
                    h.assertTrue(whips.knots.length==(enhanced?3:2),"Unexpected whip count");
                    Vec3 flat=new Vec3(gap.x,0,gap.z), climb=new Vec3(0,gap.y,0);
                    boolean caughtFlat=false,caughtClimb=false;
                    // There is a natural opening on the opposite side too. A pilot
                    // can improvise rather than being forced to touch a waypoint.
                    Vec3 alternate=gap.reverse().scale(2);
                    for(int n=0;n<RiftWall.period(enhanced);n++) {
                        h.assertTrue(!whips.struck(n,gap,gap),"Green exit intersected a whip");
                        h.assertTrue(!whips.struck(n,alternate,alternate),"Empty space between curves hurt");
                        caughtFlat|=whips.struck(n,flat,flat);
                        caughtClimb|=whips.struck(n,climb,climb);
                    }
                    h.assertTrue(caughtFlat && caughtClimb,"Missed the crossing of the two principal arms "+i);
                    // Neither endpoint touches the rope. Halfway between ticks
                    // the pilot meets it in the middle of a bent segment.
                    Vec3 cut=whips.knots[0][41].lerp(whips.knots[0][42],.5);
                    Vec3 shift=plane.normal.scale(4.5);
                    Vec3 before=whips.offset(0,plane.cross-1).add(cut).add(shift);
                    Vec3 after=whips.offset(0,plane.cross).add(cut).subtract(shift);
                    h.assertTrue(whips.struck(plane.cross,before,after),"Swept whip contact was skipped");
                }
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void departingCords(GameTestHelper h) {
        var box=new net.minecraft.world.phys.AABB(-264,-198,-210,253,181,263);
        Vec3 lock=new Vec3(1,1,1);
        for(int id:new int[]{609,709}) for(int wave=0;wave<(id==709?3:2);wave++) {
            var basis=new RiftWall.Plane(id==709,wave);
            Vec3 hole=lock.add(basis.lateral(4.35,4.35));
            var volley=new Outbound(box,lock,hole,Outbound.key(id,wave,0));
            h.assertTrue(volley.shots.isEmpty() && volley.whips!=null,"Outgoing curve turned into bullets");
            int release=RiftWall.period(id==709)-1;
            Vec3 tap=volley.whips.offset(0,release+15).add(volley.whips.knots[0][36]);
            h.assertTrue(box.contains(tap) && tap.distanceTo(lock)>100 && volley.hit(tap,tap,15),
                    "Moving strand lost collision in free flight "+id+"/"+wave);
            h.assertTrue(!volley.hit(tap,tap,volley.last+1),"Damage survived a castle exit");
            for(int j=0;j<volley.whips.knots.length;j++) {
                Vec3 end=volley.whips.offset(j,release+volley.last);
                for(Vec3 knot:volley.whips.knots[j])
                    h.assertTrue(!box.contains(end.add(knot)),"Outgoing arc ended inside the castle");
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void riftPilot(GameTestHelper h) {
        for(int id:new int[]{609,709}) for(boolean dodge:new boolean[]{false,true}) {
            boolean enhanced=id==709;
            int count=enhanced?3:2, locks=0;
            var p=new EncounterTests.Pilot(h);
            var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
            try {
                var center=h.absoluteVec(new Vec3(10.5,130,10.5));
                p.setPos(center);
                k.prepare(new TowerArena(h.getLevel(),center,10,false),id);
                h.assertTrue(k.join(p),"Unable to admit pilot");
                k.countdown=0;
                Vec3 goal=null;
                for(int tick=0;tick<320;tick++) {
                    if(dodge && goal!=null) {
                        Vec3 delta=goal.subtract(p.getBoundingBox().getCenter());
                        p.setPos(p.position().add(delta.normalize().scale(Math.min(.32,delta.length()))));
                    }
                    k.tickCount++;
                    k.tick();
                    var frame=Fx.take(p);
                    for(var s:frame.shapes()) {
                        if(s.kind()==Fx.Kind.SKY_GATE) goal=s.b();
                        if(s.kind()!=Fx.Kind.RIFT_WALL) continue;
                        int n=(int)s.width()%64;
                        if(n==0) {
                            locks++;
                            Vec3 gap=s.b().subtract(s.a());
                            h.assertTrue(gap.horizontalDistance()>3 && Math.abs(gap.y)>3,
                                    "Gate did not require a banked climb or descent");
                        }
                        if(locks==1 && n<=RiftWall.warning(enhanced))
                            h.assertTrue(p.total==0,"Rift hurt during warning");
                    }
                    if(k.recovery>0) break;
                }
                float expected=dodge?0:(enhanced?66:40)*KnightConfig.DAMAGE.get().floatValue();
                h.assertTrue(locks==count && Math.abs(p.total-expected)<.01 && k.recovery==60,
                        "Rift "+id+" dodge="+dodge+" gates="+locks+" damage="+p.total+" rest="+k.recovery);
                com.mojang.logging.LogUtils.getLogger().info("Rift {} gates {} dodge={} damage {}",id,locks,dodge,p.total);
            } finally {
                k.discard();
                Fx.take(p);
            }
        }
        h.succeed();
    }
}
