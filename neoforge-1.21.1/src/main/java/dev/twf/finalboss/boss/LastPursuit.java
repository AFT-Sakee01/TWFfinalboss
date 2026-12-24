package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarWatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.ArrayList;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Aimed offshoots from a pulsing knot of the laser net. The lock is
 * immutable after release. Strafing outruns the capped prediction. */
final class LastPursuit {
    interface Visitor { void dart(Vec3 from,Vec3 to,int color); }
    private interface IndexedVisitor { void dart(Vec3 from,Vec3 to,int color,int id); }
    private record Burst(Vec3 source,Vec3 aim,int key,int birth,StarVolley group) {}
    private final ArrayList<Burst> bursts=new ArrayList<>();
    private final Vec3 crown;
    private int next=LastLoom.FIRST;
    private Vec3 velocity=Vec3.ZERO;
    LastPursuit(Vec3 crown) { this.crown=crown; }
    private static int duration(int key) { return key&127; }

    static void visit(Vec3 crown,Vec3 aim,int key,int age,Visitor out) {
        visitIndexed(crown,aim,key,age,(a,b,c,id)->out.dart(a,b,c));
    }
    private static void visitIndexed(Vec3 crown,Vec3 aim,int key,int age,IndexedVisitor out) {
        int travel=duration(key);
        boolean hard=(key&128)!=0;
        double turn=(key>>9)*2.39996323;
        Vec3 delta=aim.subtract(crown);
        Vec3 axis=delta.lengthSqr()<.0001?new Vec3(0,1,0):delta.normalize();
        Vec3 x=Starfall.tangent(axis), y=axis.cross(x);
        int n=hard?5:3;
        for(int i=0;i<n;i++) {
            int t=age-i%3;
            if(t<0 || t>travel+18) continue;
            double a=turn+i*2.39996323;
            double reach=i==0?0:1.1+.4*i;
            Vec3 side=x.scale(cos(a)).add(y.scale(sin(a)));
            Vec3 chord=delta.add(side.scale(reach));
            // The fingers unfurl at the shield and close into a loose group.
            Vec3 arc=side.scale(1.4+.65*i);
            Vec3 before=point(crown,chord,arc,t/(double)travel);
            Vec3 after=point(crown,chord,arc,(t+1.)/travel);
            out.dart(before,after,hard?(i%3==0?2:3):(i&1),i);
        }
    }
    private static Vec3 point(Vec3 crown,Vec3 chord,Vec3 bend,double t) {
        return crown.add(chord.scale(t)).add(bend.scale(t<1?sin(PI*t):0));
    }

    int step(Fx fx,Vec3 before,Vec3 now,int tick,StarWatch watch) {
        Vec3 move=now.subtract(before);
        velocity=move.lengthSqr()>4?Vec3.ZERO:velocity.lerp(move,.58);
        boolean hard=tick>=400;
        if(tick>=next) {
            for(int node=0;node<LastLoom.NODES;node++) {
                if(!LastLoom.fire(node,tick)) continue;
                Vec3 source=crown.add(LastLoom.node(node,tick));
                int travel=min(110,max(hard?14:17,(int)ceil(now.distanceTo(source)/(hard?10:8))));
                double speed=velocity.length();
                Vec3 lead=velocity.scale(travel*min(1,(hard?.42:.37)/max(.001,speed)));
                Vec3 aim=now.add(lead);
                int key=travel|(hard?128:0)|(tick<<9);
                bursts.add(new Burst(source,aim,key,tick,new StarVolley()));
                next=tick+(hard?21:35);
                break;
            }
        }
        boolean[] hit={false};
        for(var it=bursts.iterator();it.hasNext();) {
            Burst burst=it.next();
            int age=tick-burst.birth;
            if(age>duration(burst.key)+20) { it.remove(); continue; }
            fx.shape(Fx.Kind.LAST_DART,burst.source,burst.aim,burst.key,age);
            if(!hit[0] || watch!=null) visitIndexed(burst.source,burst.aim,burst.key,age,(a,b,c,id)->{
                if(AerialCast.crosses(before,now,a,b,1.13)) {
                    hit[0]=true;
                    if(watch!=null) watch.hit(burst.group);
                } else if(watch!=null) {
                    watch.sphere(burst.group,id,before,now,a,b,1.13);
                    watch.line(b,b.subtract(a),now,1.13,min(LastSky.END-tick-1,duration(burst.key)+18+id%3-age),null);
                }
            });
            if(age==duration(burst.key)+20 || tick==LastSky.END-1) burst.group.finish();
        }
        return hit[0]?(hard?16:12):0;
    }
}
