package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Compare the server's reduced queries to an exhaustive sweep of the rendered segments. */
@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class BarrageCullingTests {
    private record Shot(Vec3 a,Vec3 b) {}
    private interface Query { boolean hit(Vec3 before,Vec3 now); }
    private interface Formation { boolean visit(Starfall.Visitor visitor); }

    private static boolean reference(Shot s,Vec3 before,Vec3 now,double radius) {
        Vec3 a=s.a.subtract(before), v=s.b.subtract(now).subtract(a);
        double u=Math.max(0,Math.min(1,-a.dot(v)/Math.max(1e-9,v.lengthSqr())));
        return a.add(v.scale(u)).lengthSqr()<=radius*radius;
    }

    private static void compare(List<Shot> shots,double radius,Query query) {
        if(shots.isEmpty()) throw new AssertionError("No rendered segments to compare");
        for(int i=0;i<9;i++) {
            Shot shot=shots.get(i*(shots.size()-1)/8);
            Vec3 d=new Vec3(Math.cos(i*2.31),.36,Math.sin(i*2.31)).normalize();
            for(double offset:new double[]{0,radius-.001,radius+.001,9}) {
                // Cross the midpoint at speed, then follow on parallel paths
                // either side of the collision boundary and well away from it.
                Vec3 from=shot.a.add(d.scale(offset==0?2:offset));
                Vec3 to=shot.b.add(d.scale(offset==0?-2:offset));
                boolean expected=shots.stream().anyMatch(s->reference(s,from,to,radius));
                if(expected!=query.hit(from,to))
                    throw new AssertionError("Sweep mismatch for "+from+" to "+to+", expected "+expected);
            }
        }
    }

    private static void formation(double radius,Formation formation) {
        var shots=new ArrayList<Shot>();
        formation.visit((a,b,row,index)->{ shots.add(new Shot(a,b)); return false; });
        compare(shots,radius,(from,to)->formation.visit(new Starfall.Pilot(from,to,radius)));
    }

    @GameTest(template="arena",batch="castle_air")
    public static void projectedRowsMatchFullFormation(GameTestHelper h) {
        Vec3 center=new Vec3(29_999_800.35,125,-29_999_800.16);
        for(boolean twin:new boolean[]{false,true}) {
            int wave=twin?1:0;
            Vec3 goal=center.add(twin?new Vec3(0,7,0):new Vec3(3,-5,2));
            for(int tick:new int[]{18,26,33,34,Starfall.end(twin,twin?1:0)}) {
                formation(Starfall.HIT,v->Starfall.shell(center,goal,twin,wave,tick,v));
                formation(1.16,v->Starfall.belts(center,goal,twin,tick,v));
                formation(Starfall.THREAD_HIT,v->Starfall.weave(center,goal,wave,tick,v));
            }
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="last_sky")
    public static void pilotBoundsMatchAllCrystals(GameTestHelper h) {
        for(AABB box:new AABB[]{new AABB(-182,-112,-224,271,98,194),new AABB(-34,-10,-44,46,39,29)}) {
            double span=new Vec3(box.getXsize(),box.getYsize(),box.getZsize()).length();
            for(int tick:new int[]{0,1,27,80,96,227,399,400,401,500,599}) {
                int first=tick;
                for(int t=1;t<=tick && .76*(t*(.76+.012*t))<=span;t++) first--;
                if(LastSalvo.firstBirth(tick,box)!=first) throw new AssertionError("Flight window at "+tick);
                var shots=new ArrayList<Shot>();
                LastSalvo.visit(tick,box,(a,b,kind,alpha)->shots.add(new Shot(a,b)));
                compare(shots,LastSalvo.HIT,(from,to)->LastSalvo.hit(from,to,tick,box));
            }
        }
        h.succeed();
    }
}
