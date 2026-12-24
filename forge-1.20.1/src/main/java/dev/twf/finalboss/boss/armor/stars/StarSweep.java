package dev.twf.finalboss.boss.armor.stars;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Distance is measured outside the attack's own hurt volume, not the rendered tip. */
final class StarSweep {
    static final int IN=1, OUT=2, HIT=4;
    static final double MARGIN=.75;
    private StarSweep() {}

    static int sphere(Vec3 from,Vec3 to,Vec3 a,Vec3 b,double radius,boolean flat) {
        double x=a.x-from.x,y=flat?0:a.y-from.y,z=a.z-from.z;
        double dx=b.x-to.x-x,dy=flat?0:b.y-to.y-y,dz=b.z-to.z-z;
        double d=dx*dx+dy*dy+dz*dz;
        if(d<1e-12) return 0;
        double dot=x*dx+y*dy+z*dz;
        double t=max(0,min(1,-dot/d));
        double near=sq(x+t*dx)+sq(y+t*dy)+sq(z+t*dz);
        if(near>sq(radius+MARGIN)) return 0;
        if(near<=radius*radius) return HIT;
        return (dot<0?IN:0) | (sq(x+dx)+sq(y+dy)+sq(z+dz)>sq(radius+MARGIN)?OUT:0);
    }

    // Squared distance to an AABB is convex along a line. At corners, inflating
    // all three axes by .75 would allow a miss as far as sqrt(3)*.75.
    static int box(AABB box,Vec3 a,Vec3 b) {
        if(max(a.x,b.x)<box.minX-MARGIN || min(a.x,b.x)>box.maxX+MARGIN
                || max(a.y,b.y)<box.minY-MARGIN || min(a.y,b.y)>box.maxY+MARGIN
                || max(a.z,b.z)<box.minZ-MARGIN || min(a.z,b.z)>box.maxZ+MARGIN) return 0;
        if(box.contains(a) || box.contains(b) || box.clip(a,b).isPresent()) return HIT;
        double x=b.x-a.x,y=b.y-a.y,z=b.z-a.z;
        if(x*x+y*y+z*z<1e-12) return 0;
        boolean in=slope(box,a.x,a.y,a.z,x,y,z)<0;
        boolean out=box.distanceToSqr(b)>MARGIN*MARGIN;
        if(out && box.distanceToSqr(a)>MARGIN*MARGIN) {
            if(!in || slope(box,b.x,b.y,b.z,x,y,z)<=0) return 0;
            double lo=0,hi=1;
            for(int i=0;i<24;i++) {
                double t=(lo+hi)/2;
                if(slope(box,a.x+x*t,a.y+y*t,a.z+z*t,x,y,z)<0) lo=t;
                else hi=t;
            }
            if(box.distanceToSqr(a.lerp(b,hi))>MARGIN*MARGIN+1e-10) return 0;
        }
        return (in?IN:0)|(out?OUT:0);
    }

    private static double sq(double x) { return x*x; }
    private static double outside(double x,double lo,double hi) { return x-max(lo,min(x,hi)); }
    private static double slope(AABB box,double x,double y,double z,double dx,double dy,double dz) {
        return dx*outside(x,box.minX,box.maxX)+dy*outside(y,box.minY,box.maxY)+dz*outside(z,box.minZ,box.maxZ);
    }

    /** First future contact, in ticks. A negative result is a miss. */
    static double eta(Vec3 position,Vec3 velocity,Vec3 target,double radius,double ticks,boolean flat) {
        double x=target.x-position.x,y=flat?0:target.y-position.y,z=target.z-position.z;
        double v=velocity.x*velocity.x+(flat?0:velocity.y*velocity.y)+velocity.z*velocity.z;
        double dot=x*velocity.x+y*velocity.y+z*velocity.z;
        if(v<1e-10 || dot<=0) return -1;
        double disc=dot*dot-v*(x*x+y*y+z*z-radius*radius);
        if(disc<0) return -1;
        double t=(dot-sqrt(disc))/v;
        return t>0 && t<=ticks?t:-1;
    }
}
