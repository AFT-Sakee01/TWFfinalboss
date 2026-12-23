package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class StarfallFlightTests {
    private interface Sample { void at(int tick,Starfall.Visitor points); }
    private record Segment(Vec3 a,Vec3 b) {
        Vec3 velocity() { return b.subtract(a); }
    }

    private static Map<Integer,Segment> frame(GameTestHelper h,Sample path,int tick) {
        var result=new LinkedHashMap<Integer,Segment>();
        path.at(tick,(a,b,row,i)->{
            h.assertTrue(result.put((row<<16)|i,new Segment(a,b))==null,"Repeated projectile identity");
            return false;
        });
        return result;
    }

    private static void verify(GameTestHelper h,Vec3 center,Vec3 door,Sample path,int release,boolean shell,int key) {
        var last=frame(h,path,release);
        var launch=frame(h,path,release+1);
        var far=frame(h,path,release+320);
        h.assertTrue(last.size()>=(shell?300:80) && launch.keySet().equals(last.keySet())
                && far.keySet().equals(launch.keySet()),"Part of the sphere vanished at release");
        int octants=0;
        // Compare the actual outgoing simulation against the independent path
        // sample, including at GameTest origins millions of blocks from zero.
        var volley=new Outbound(new AABB(center,center).inflate(1024),center,door,key);
        double rate=shell?AerialCast.rate(key>>>16):1;
        h.assertTrue(volley.shots.size()==last.size(),"Changed shot count at handover");
        int index=0;
        for(var id:last.keySet()) {
            var origin=last.get(id);
            var first=launch.get(id);
            var beyond=far.get(id);
            h.assertTrue(first.a.distanceToSqr(origin.b)<1e-16,"Gap in projectile track");
            if(shell) h.assertTrue(first.a.distanceToSqr(center)<1e-16
                    && origin.velocity().distanceToSqr(first.velocity())<1e-16,"Lance bounced at convergence");
            Vec3 delta=beyond.b.subtract(center);
            var shot=volley.shots.get(index++);
            h.assertTrue(shot.at().distanceToSqr(first.a)<1e-16 && shot.point(1/rate).distanceToSqr(first.b)<1e-16,
                    "Discontinuous launch in free flight");
            h.assertTrue(delta.length()>270 && shot.point(320/rate).distanceToSqr(beyond.b)<1e-14,
                    "Outward shell stopped or changed velocity");
            h.assertTrue(!AerialCast.crosses(door,door,first.a,beyond.b,Starfall.HIT),"Exit blocked on second pass");
            octants|=1<<((delta.x>0?1:0)|(delta.y>0?2:0)|(delta.z>0?4:0));
        }
        h.assertTrue(octants==255,"Expansion flattened or lost an octant");
    }

    @GameTest(template="arena",batch="castle_air")
    public static void outgoingShellsAndBelts(GameTestHelper h) {
        Vec3 center=h.absoluteVec(new Vec3(10.5,130,10.5));
        Vec3 door=center.add(new Vec3(-.47,.69,.55).normalize().scale(2.8));
        for(boolean enhanced:new boolean[]{false,true}) {
            for(int j=0;j<=(enhanced?1:0);j++) {
                int layer=j;
                verify(h,center,door,(tick,out)->Starfall.shellLayer(center,door,enhanced,1,layer,tick,out),
                        Starfall.end(enhanced,layer),true,Outbound.key(enhanced?703:603,1,layer));
            }
            Vec3 exit=center.add(0,9,0);
            verify(h,center,exit,(tick,out)->Starfall.belts(center,exit,enhanced,tick,out),
                    Starfall.beltEnd(enhanced),false,Outbound.key(enhanced?704:604,0,0));
        }
        h.succeed();
    }
}
