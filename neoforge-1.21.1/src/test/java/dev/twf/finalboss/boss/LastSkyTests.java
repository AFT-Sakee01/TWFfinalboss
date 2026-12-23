package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class LastSkyTests {
    private static void check(boolean valid,String reason) {
        if(!valid) throw new AssertionError(reason);
    }

    @GameTest(template="arena",batch="last_sky")
    public static void auroraSweepAndTravel(GameTestHelper h) {
        checkTravel();
        h.succeed();
    }

    private static void checkTravel() {
        Vec3 root=new Vec3(-1749213.5,162,2472955.5);
        var band=LastSky.BANDS[0];
        int tick=52;
        for(int index:new int[]{-10,0,1,7}) {
            // Use a real generated strand rather than an arbitrary curve near the rider.
            Vec3 near=band.u.scale(index*band.pitch);
            boolean sampled=band.visit(near,near,tick,40,(line,first,last)->{
                Vec3 a=line.point(0,tick-1), b=line.point(1,tick-1);
                Vec3 c=line.point(0,tick), d=line.point(1,tick);
                Vec3 before=root.add(a.lerp(b,.5)), now=root.add(c.lerp(d,.5));
                Vec3 cross=b.subtract(a).cross(band.u).normalize().scale(5);
                check(LastSky.hit(before,now,root,tick),"Missed a strand's moving midpoint");
                check(LastSky.hit(before.add(cross),now.subtract(cross),root,tick),"Missed a fast crossing");
                check(!LastSky.hit(before,before,root,129),"Faded seam still hit a pilot");
                return true;
            });
            check(sampled,"Failed to locate a strand");
        }
        check(band.light(10,410)==0 && band.light(24,410)==1,"Castle pulse travel lost");
        for(var arc:LastSky.BANDS) check(arc.light(399,0)<1 && arc.light(400,260)==1,
                "A band went live early or missed the eclipse");
        check(!LastSky.hit(root,root,root,0) && !LastSky.hit(root,root,root,600),"Damage outside timer");
    }

    @GameTest(template="arena",batch="last_sky")
    public static void wholeCastleCoverage(GameTestHelper h) {
        checkCoverage();
        h.succeed();
    }

    private static void checkCoverage() {
        int[] hits=new int[3];
        int reached=0, samples=0, max=0;
        for(int x=-2;x<=2;x++) for(int y=-2;y<=2;y++) for(int z=-2;z<=2;z++) {
            Vec3 point=new Vec3(x*108.75,y*63.5,z*114.25);
            int next=0, count=0;
            for(int age=0;age<600;age++) {
                if(age<next || !LastSky.hit(point,point,Vec3.ZERO,age)) continue;
                hits[age/200]++;
                count++;
                next=age+LastJudgment.protection(age);
            }
            if(count>0) reached++;
            max=Math.max(max,count);
            samples++;
        }
        check(reached>samples*.8 && max<16,"Insufficient coverage or an unavoidable kill lane");
        check(hits[0]+hits[1]+hits[2]<=271 && max<=5,"Auroras exceeded half of the 543-hit/10-peak baseline");
        // Each band has a quiet interval before the final three-way aurora.
        check(hits[0]>20 && hits[1]>20 && hits[2]>2*Math.max(hits[0],hits[1]),
                "Totality did not double the previous peak aurora pressure");
        System.out.println("Last sky across "+samples+" sites: "+reached+" reached, hits by phase "
                +hits[0]+"/"+hits[1]+"/"+hits[2]+", peak "+max);
    }

    public static void main(String[] args) {
        checkTravel();
        checkCoverage();
    }
}
