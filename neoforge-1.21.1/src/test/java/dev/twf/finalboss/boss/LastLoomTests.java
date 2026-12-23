package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static java.lang.Math.*;
import static dev.twf.finalboss.boss.LastLoom.*;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class LastLoomTests {
    private static void check(boolean pass,String reason) {
        if(!pass) throw new AssertionError(reason);
    }

    private static Vec3 midpoint(Vec3[] path,int j) {
        return path[j].lerp(path[j+1],.5);
    }

    private static void schedule() {
        int[] early=new int[NODES], late=new int[NODES];
        int peak=0,inner=0,outer=0;
        for(int tick=0;tick<600;tick++) {
            Frame f=frame(tick);
            int firing=0,live=0;
            for(int i=0;i<NODES;i++) {
                Vec3 p=f.knots[i];
                check(p.y>=15 && p.y<=32 && p.horizontalDistance()>=22 && p.horizontalDistance()<=40,
                        "Knot left its launch envelope");
                if(!fire(i,tick)) continue;
                firing++;
                if(tick<400) early[i]++; else late[i]++;
                check(tick>=80 && flash(i,tick)==0 && flash(i,tick-6)==-6,
                        "A launch lacked a charging pulse or muzzle flash");
            }
            check(firing<=1,"Multiple knots fired together");
            int starts=0;
            for(Wire w:f.wires) {
                check(w.now[0].equals(f.knots[w.source]) && w.now[STEPS].equals(f.knots[w.target]),
                        "A filament detached from a moving emitter");
                if(w.elapsed==0) starts++;
                boolean active=false;
                for(int j=0;j<STEPS;j++) {
                    if(!w.live(j)) continue;
                    active=true;
                    if(w.phase(j)!=0) continue;
                    Vec3 from=midpoint(w.before,j), to=midpoint(w.now,j);
                    check(hit(from,to,tick),"Contact lost along the illuminated edge");
                    if(to.horizontalDistance()>48) outer++;
                    if(to.horizontalDistance()<23 && to.y<3) inner++;
                }
                if(active) live++;
            }
            check(starts==firing,"Pulse did not originate at a firing knot");
            peak=max(peak,live);
        }
        for(int i=0;i<NODES;i++) {
            check(early[i]==8 && late[i]>=8 && late[i]<=9,"Wrong launch cadence");
            check(!fire(i,600) && !fire(i,-1),"Emitter outlived the encounter");
        }
        check(peak<=NODES && inner>0 && outer>0,"Web is solid or fails to reach both flight bands");
        System.out.println("Loom pulse fronts over deck="+inner+", beyond r48="+outer+", peak active arcs="+peak);
    }

    private static void crossings() {
        Wire w=frame(FIRST).wires[0];
        Vec3 a=midpoint(w.before,0), b=midpoint(w.now,0);
        Vec3 side=w.now[1].subtract(w.now[0]).cross(new Vec3(0,1,0)).normalize().scale(5);
        check(!hit(a,a,FIRST-1),"Charging filament hit before release");
        check(hit(a.add(side),b.subtract(side),FIRST),"Fast transverse crossing was missed");
        check(!hit(midpoint(w.before,12),midpoint(w.now,12),FIRST),"Dark section dealt damage");
        check(!hit(a,b,600),"Laser contact outlived the survival timer");
    }

    @GameTest(template="arena",batch="last_sky")
    public static void loomLaunchAndDischarge(GameTestHelper helper) {
        schedule();
        crossings();
        helper.succeed();
    }

    public static void main(String[] args) {
        schedule();
        crossings();
    }
}
