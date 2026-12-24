package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarWatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** A salvo's free flight, shared between the renderer and the server. Only its
 * two control points, formation code and elapsed ticks travel over the network. */
final class Outbound {
    static final int VIOLET=0xbf8aff, ICE=0x70eaff;
    record Shot(Vec3 at, Vec3 step, double exit, double radius, int rgb) {
        Vec3 point(double time) { return at.add(step.scale(time)); }
    }
    final List<Shot> shots=new ArrayList<>();
    private final AABB bounds;
    int last;
    RiftWall.Whips whips;
    int releaseAge;

    static int key(int id,int wave,int variant) { return id<<16 | wave<<8 | variant; }
    Outbound(AABB bounds,Vec3 a,Vec3 b,int key) {
        this.bounds=bounds;
        int id=key>>>16, wave=key>>>8&255, part=key&255;
        boolean upgraded=id>=700;
        switch(id) {
            // A shell's tips cross the centre at attack speed. Slowing the second
            // half would close the escape route just as the next gate changes.
            // Compute velocity in the formation's local frame. Subtracting two
            // large world positions loses precision across long free flights.
            case 603,703,710 -> Starfall.shellLayer(Vec3.ZERO,b.subtract(a),upgraded,wave,part,Starfall.end(upgraded,part)+1,
                    (p,q,layer,index)->add(a.add(p),q.subtract(p).scale(AerialCast.rate(id)),Starfall.HIT,
                            Starfall.shellColor(upgraded,layer,index)));
            case 604,704 -> {
                int release=part==0?Starfall.beltEnd(upgraded):part;
                Starfall.belts(Vec3.ZERO,b.subtract(a),upgraded,release+1,release,
                        (p,q,row,i)->add(a.add(p),q.subtract(p),1.16,Starfall.beltColor(upgraded,row)));
            }
            case 601,701 -> {
                var salvo=CometVolley.decode(a,b,part<<24);
                double t=salvo.flight.ticks;
                for(var s:salvo.flight.shots) {
                    Vec3 p=salvo.point(s,t);
                    // Preserve axial speed while unwinding the corkscrew.
                    Vec3 v=p.subtract(salvo.point(s,t-.25)).scale(4);
                    add(p,v,salvo.flight.hitRadius,id==601?Starfall.GOLD:wave==3?Starfall.ROSE:VIOLET);
                }
            }
            case 602,702 -> Starfall.weave(a,b,wave,58,(p,q,strand,i)->
                    add(q,q.subtract(p),Starfall.THREAD_HIT,upgraded?(strand==0?VIOLET:Starfall.ROSE):
                            strand==0?ICE:strand==1?Starfall.GOLD:0xff8b4e));
            case 607,707 -> {
                Vec3 radial=b.subtract(a).normalize();
                Vec3 side=radial.cross(abs(radial.y)>.96?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
                boolean reverse=part==1;
                int end=upgraded?35:45, pass=reverse?31:upgraded?24:34;
                HaloRush.ranks(a,radial,side,upgraded,reverse,wave,end,pass,(p,q,rgb,i)->
                        add(q,q.subtract(p),upgraded?1.38:1.31,rgb));
            }
            case 608,708 -> add(a,b.subtract(a),.81,part==1?VIOLET:upgraded?Starfall.ROSE:ICE);
            case 609,709 -> {
                releaseAge=RiftWall.period(upgraded)-1;
                whips=new RiftWall.Whips(new RiftWall.Plane(upgraded,wave),a,b);
                last=whips.remaining(bounds,releaseAge);
            }
            case 711 -> {
                Vec3 axis=b.subtract(a).normalize(), side=Starfall.tangent(axis), up=axis.cross(side);
                double phase=part>=128?(wave==0?.157:-.188):(wave%2==0?1:-1)*.133;
                for(int i=0;i<16;i++) {
                    double angle=i*PI/8+phase*(part&127);
                    Vec3 at=b.add(Starfall.radial(side,up,angle,3.7));
                    Vec3 prev=b.add(axis.scale((i%2==0?1:-1)*.43)).add(Starfall.radial(side,up,angle-phase,4.02));
                    add(at,at.subtract(prev),1.07,i%2==0?0xff4d62:0xae76ff);
                }
            }
        }
    }
    private static double limit(double x,double v,double lo,double hi) {
        if(x<lo || x>hi) return 0;
        return v>0?(hi-x)/v:v<0?(lo-x)/v:Double.POSITIVE_INFINITY;
    }
    // Intersect the forward ray with all six faces once. The last swept tick is
    // fractional for most shots. A tower on one side may be much farther away.
    static double exit(AABB box,Vec3 p,Vec3 v) {
        return min(limit(p.x,v.x,box.minX,box.maxX),min(limit(p.y,v.y,box.minY,box.maxY),
                limit(p.z,v.z,box.minZ,box.maxZ)));
    }
    private boolean add(Vec3 at,Vec3 step,double radius,int color) {
        double end=exit(bounds,at,step);
        if(end>0 && step.lengthSqr()>1e-8) {
            shots.add(new Shot(at,step,end,radius,color));
            last=max(last,(int)ceil(end));
        }
        return false;
    }
    boolean hit(Vec3 from,Vec3 to,int age) {
        return hit(from,to,age,null,null,0);
    }
    boolean hit(Vec3 from,Vec3 to,int age,StarWatch watch,StarVolley group,int first) {
        if(whips!=null)
            return age<=last && bounds.contains(to) && whips.struck(releaseAge+age,from,to);
        double t=age-1, span=to.distanceTo(from);
        for(int i=0;i<shots.size();i++) {
            Shot s=shots.get(i);
            if(t>=s.exit) continue;
            // Reject distant rays without allocating a position vector per bullet per tick.
            Vec3 p=s.at, v=s.step;
            double r=span+s.radius+(watch==null?0:StarWatch.MARGIN);
            double reach=watch!=null && watch.listening()?min(s.exit-t,1+StarWatch.HORIZON):1;
            if(abs(from.x-p.x-t*v.x)>r+abs(v.x)*reach || abs(from.z-p.z-t*v.z)>r+abs(v.z)*reach
                    || abs(from.y-p.y-t*v.y)>r+abs(v.y)*reach) continue;
            double dt=min(1,s.exit-t);
            Vec3 end=dt==1?to:from.lerp(to,dt),a=s.point(t),b=s.point(t+dt);
            if(AerialCast.crosses(from,end,a,b,s.radius)) return true;
            if(watch!=null) {
                watch.sphere(group,first+i,from,end,a,b,s.radius);
                watch.line(b,v,to,s.radius,s.exit-age,null);
            }
        }
        return false;
    }
}
