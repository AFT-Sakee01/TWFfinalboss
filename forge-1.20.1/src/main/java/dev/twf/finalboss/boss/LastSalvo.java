package dev.twf.finalboss.boss;

import java.util.ArrayList;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One deterministic launch table for server and client. Directions rotate at
 * the muzzle. Once fired, the crystals spread without steering or returning. */
final class LastSalvo {
    static final double HIT=.96;
    static final double BASE=.76, ACCEL=.012;
    private static final double CORE_SPEED=.93, DRIFT=.16, BOOST=1.22;
    private static final double MIN_SPEED=.76, MAX_CORE_SPEED=(CORE_SPEED+DRIFT)*BOOST;
    static final int CORE=-1;
    record Ray(Vec3 origin,Vec3 axis,double speed,int color,int node) {
        double distance(int t) { return speed*t*(BASE+ACCEL*t); }
        Vec3 point(int t) {
            // Leave the source slowly enough to show its shape, then accelerate
            // through the entire castle. Distance is strictly increasing.
            return origin.add(axis.scale(distance(t)));
        }
        // Include both boundary faces and let the final segment fly past
        // the field. Rendering and collisions use the same starting point.
        Vec3 start(double distance,AABB box) {
            double x=origin.x+distance*axis.x, y=origin.y+distance*axis.y, z=origin.z+distance*axis.z;
            return x<box.minX || x>box.maxX || y<box.minY || y>box.maxY || z<box.minZ || z>box.maxZ
                    ? null : new Vec3(x,y,z);
        }
    }
    interface Visitor { void shot(Vec3 before,Vec3 now,int kind,double alpha); }
    private LastSalvo() {}

    // One sample per equal-area latitude strip. Turn the spiral between
    // launches and vary the latitude inside each strip to avoid fixed lanes.
    private static final double GOLDEN=2.399963229728653;
    private static int upperCount(int birth) { return birth<400?13:18; }
    static int coreCount(int birth) { return upperCount(birth)+7+birth%3; }
    private static Vec3 unit(double az,double rise) {
        double r=sqrt(max(0,1-rise*rise));
        return new Vec3(cos(az)*r,rise,sin(az)*r);
    }
    private static Vec3 sphere(int i,int n,double spin,double phase) {
        double rise=2*(i+.5+.49*sin(phase+GOLDEN*i))/n-1;
        return unit(spin+GOLDEN*i+.12*sin(phase*.73+i),rise);
    }
    private static Ray core(int birth,int index) {
        boolean hard=birth>=400;
        // Keep the old indices so every upper and grazing shot retains its
        // bearing, speed and colour. Never construct the lower hemisphere.
        int n=2*upperCount(birth), i=index+n/2;
        double t=birth+.53*max(0,birth-400);
        double drift=sin(t*.117+i*GOLDEN*3.15);
        Vec3 axis;
        if(i<n) {
            axis=sphere(i,n,.341*t+.27*sin(.053*t),.793*t);
            if(birth%10==0 && i==n-1) axis=new Vec3(0,1,0);
        } else {
            // Retain crossing, grazing streams at the battlements.
            int j=i-n;
            double angle=j*GOLDEN+(j%2==0?1:-1)*.097*t+.21*drift;
            double tilt=.16*t+j*GOLDEN;
            double rise=j<4 ? -.02+.101*sin(tilt) : (j%2==0?1:-1)*(.16+.065*sin(tilt));
            axis=unit(angle,rise);
        }
        int color=hard?(i%5==0?1:i%3==0?2:3):i>=n?0:i%3;
        return new Ray(Vec3.ZERO,axis,(CORE_SPEED+DRIFT*drift)*(hard?BOOST:1),color,CORE);
    }
    private static void spray(ArrayList<Ray> list,int index,int birth) {
        Vec3 source=LastLoom.node(index,birth);
        double phase=index*GOLDEN+birth*.092;
        int count=birth<400?8:11;
        for(int i=count/2;i<count;i++) {
            Vec3 axis=sphere(i,count,atan2(source.z,source.x)+phase,birth*.71+index);
            if(axis.y<0) continue; // The odd-sized volley straddles the equator.
            list.add(new Ray(source,axis,1.48+.19*cos(i+phase),LastLoom.kind(index),index));
        }
    }
    private static Ray[][] launches() {
        Ray[][] all=new Ray[LastSky.END][];
        for(int tick=0;tick<all.length;tick++) {
            var volley=new ArrayList<Ray>();
            for(int j=0;j<coreCount(tick);j++) volley.add(core(tick,j));
            for(int i=0;i<LastLoom.NODES;i++) if(LastLoom.fire(i,tick)) spray(volley,i,tick);
            all[tick]=volley.toArray(Ray[]::new);
        }
        return all;
    }
    private static final Ray[][] RAYS=launches();
    static Ray[] launched(int tick) { return RAYS[tick]; }

    private static double travel(int t) { return t*(BASE+ACCEL*t); }
    private static double sq(double x) { return x*x; }
    static int firstBirth(int time,AABB box) {
        if(time<0 || time>=LastSky.END) return time+1;
        double span=sqrt(sq(box.maxX-box.minX)+sq(box.maxY-box.minY)+sq(box.maxZ-box.minZ));
        int lo=0, hi=time;
        while(lo<hi) {
            int mid=(lo+hi)>>>1;
            if(MIN_SPEED*travel(time-mid)>span) lo=mid+1;
            else hi=mid;
        }
        return lo;
    }

    // Cache the complete flight only for render passes and geometry tests.
    private static final ThreadLocal<Slice> ACTIVE=ThreadLocal.withInitial(Slice::new);
    private static final class Slice {
        final ArrayList<Segment> shots=new ArrayList<>();
        int tick=-1;
        AABB field;
        void update(int time,AABB box) {
            if(time==tick && box.equals(field)) return;
            field=box;
            tick=time;
            shots.clear();
            int first=firstBirth(time,box);
            for(int birth=time;birth>=first;birth--) {
                int t=time-birth;
                double travel=travel(t);
                for(Ray ray:RAYS[birth]) {
                    Vec3 a=ray.start(ray.speed*travel,box);
                    if(a!=null) shots.add(new Segment(a,ray.point(t+1),ray.color));
                }
            }
        }
    }
    private record Segment(Vec3 from,Vec3 to,int color) {}
    private static Slice slice(int tick,AABB field) {
        Slice s=ACTIVE.get();
        s.update(tick,field);
        return s;
    }
    static void visit(int tick,AABB field,Visitor out) {
        for(var s:slice(tick,field).shots) out.shot(s.from,s.to,s.color,1);
    }
    private static boolean misses(double origin,double axis,double start,double end,double lo,double hi) {
        double a=origin+start*axis, b=origin+end*axis;
        return a<lo && b<lo || a>hi && b>hi;
    }
    interface Sample {
        void segment(int birth,int index,Ray ray,Vec3 a,Vec3 b,boolean hit);
    }

    // Inverse of the actual accelerating flight law, in ticks since launch.
    static double time(Ray ray,double distance) {
        return (sqrt(BASE*BASE+4*ACCEL*distance/ray.speed)-BASE)/(2*ACCEL);
    }
    static int lastTick(int birth,AABB field) {
        int end=birth;
        for(Ray ray:RAYS[birth]) {
            double exit=Outbound.exit(field,ray.origin,ray.axis);
            int t=(int)floor(time(ray,exit));
            // start() includes the face, and the last segment may cross the boundary.
            if(ray.start(ray.distance(t+1),field)!=null) t++;
            else if(t>0 && ray.start(ray.distance(t),field)==null) t--;
            end=max(end,birth+t);
        }
        return min(LastSky.END-1,end);
    }

    // Core rays move radially outwards. A whole launch can be skipped
    // when even its fastest or slowest crystal cannot reach the pilot's
    // swept range. The trailing node sprays have different origins.
    static boolean hit(Vec3 before,Vec3 now,int tick,AABB field) {
        return hit(before,now,tick,field,0,0,null);
    }
    static boolean hit(Vec3 before,Vec3 now,int tick,AABB field,double extra,int horizon,Sample sample) {
        int first=firstBirth(tick,field);
        boolean touched=false;
        double radius=HIT+extra;
        double r=now.length(), pad=before.distanceTo(now)+radius+1e-7;
        double near=r-pad, far=r+pad;
        double x1=min(before.x,now.x)-radius, x2=max(before.x,now.x)+radius;
        double y1=min(before.y,now.y)-radius, y2=max(before.y,now.y)+radius;
        double z1=min(before.z,now.z)-radius, z2=max(before.z,now.z)+radius;
        for(int birth=tick;birth>=first;birth--) {
            int t=tick-birth;
            double start=travel(t), end=travel(t+1+horizon);
            int skip=MIN_SPEED*start>far || MAX_CORE_SPEED*end<near ? coreCount(birth) : 0;
            Ray[] rays=RAYS[birth];
            for(int i=skip;i<rays.length;i++) {
                Ray ray=rays[i];
                double distance=ray.speed*start, next=ray.speed*end;
                if(ray.node==CORE && (distance>far || next<near)) continue;
                // Allocate endpoints only for shots in the pilot's swept box.
                Vec3 o=ray.origin, d=ray.axis;
                if(misses(o.x,d.x,distance,next,x1,x2) || misses(o.y,d.y,distance,next,y1,y2)
                        || misses(o.z,d.z,distance,next,z1,z2)) continue;
                Vec3 a=ray.start(distance,field);
                if(a==null) continue;
                Vec3 b=ray.point(t+1);
                boolean hit=AerialCast.crosses(before,now,a,b,HIT);
                if(sample==null) {
                    if(hit) return true;
                } else {
                    // Do not short-circuit: a later launch may also touch this pilot.
                    sample.segment(birth,i,ray,a,b,hit);
                    touched|=hit;
                }
            }
        }
        return touched;
    }
}
