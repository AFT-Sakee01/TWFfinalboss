package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarWatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Common world-space trajectories. Each sample is an actual bullet, not a solid
 * damage sphere. The renderer and the server visit the same pairs of endpoints. */
final class Starfall {
    static final int GOLD=0xffc355, ROSE=0xff5999;
    static final int ARM=18;
    static final double GATE_DISTANCE=7, HIT=1.24, THREAD_HIT=1.19;
    private static final double BEVEL=.055, BELT_WAVE=.37, HELIX_RADIUS=1.95;
    private static final Vec3 UP=new Vec3(0,1,0), X=new Vec3(1,0,0), Z=new Vec3(0,0,1);
    private Starfall() {}
    private record Range(double lo,double hi) {
        boolean misses(double a,double b) { return min(a,b)>hi || max(a,b)<lo; }
    }
    interface Visitor {
        boolean bullet(Vec3 before,Vec3 after,int strand,int index);
        // Rendering and launching outgoing shots need every row.
        default Range along(Vec3 from,Vec3 to,Vec3 axis) { return null; }
    }

    // Work in the moving formation's frame. Each bullet follows a chord
    // for one tick, so disjoint projected intervals cannot touch mid-tick.
    record Pilot(Vec3 before,Vec3 now,double hit,StarWatch watch,StarVolley group,double rate) implements Visitor {
        Pilot(Vec3 before,Vec3 now,double hit) { this(before,now,hit,null,null,1); }
        double reach() { return hit+(watch==null?0:StarWatch.MARGIN); }
        @Override public boolean bullet(Vec3 a,Vec3 b,int strand,int index) {
            if(AerialCast.crosses(before,now,a,b,hit)) return true;
            if(watch!=null) {
                watch.sphere(group,strand*65536+index,before,now,a,b,hit);
                if(watch.listening()) watch.line(b,b.subtract(a).scale(rate),now,hit,StarWatch.HORIZON,null);
            }
            return false;
        }
        @Override public Range along(Vec3 from,Vec3 to,Vec3 axis) {
            if(axis.lengthSqr()<.99) return null;
            double a=before.subtract(from).dot(axis), b=now.subtract(to).dot(axis);
            double pad=reach()+1e-6; // rounding at the world border
            return new Range(min(a,b)-pad,max(a,b)+pad);
        }
    }
    static Vec3 tangent(Vec3 axis) {
        return axis.cross(abs(axis.y)>.96?X:UP).normalize();
    }
    static int end(boolean twin,int layer) { return twin?34+layer*8:39; }
    static int beltEnd(boolean finale) { return finale?106:88; }
    static int shellColor(boolean twin,int layer,int index) {
        return twin?(layer==0?ROSE:0xb584ff):index%5==0?0xff884d:GOLD;
    }
    static int beltColor(boolean finale,int strand) {
        return strand%2==0?(finale?ROSE:GOLD):(finale?0xb584ff:0xff8666);
    }
    static double aperture(boolean twin,int layer) { return twin?(layer==0?.59:.52):.67; }
    private static double speed(boolean enhanced) { return enhanced?1.15:.91; }
    private static double signedRadius(boolean twin,int layer,double age) {
        return min(19+(twin?layer*4:0),(end(twin,layer)-age)*speed(twin));
    }
    static double radius(boolean twin,int layer,double age) {
        return max(0,signedRadius(twin,layer,age));
    }

    // The cast draws only the closing layers. At each layer's own crossing
    // the independent outgoing flight takes over, even while the other closes.
    static boolean shell(Vec3 center,Vec3 door,boolean twin,int wave,int tick,Visitor out) {
        for(int layer=0;layer<=(twin?1:0);layer++)
            if(tick<=end(twin,layer) && shellLayer(center,door,twin,wave,layer,tick,out)) return true;
        return false;
    }

    // A negative radius carries each lance through the origin along its last
    // inward segment. Freeze the azimuth there so distant lances never gain
    // angular speed. The antipodal opening keeps the escape route clear on
    // both passes. The second layer reaches the centre eight ticks later.
    static boolean shellLayer(Vec3 center,Vec3 door,boolean twin,int wave,int layer,int tick,Visitor out) {
        Vec3 axis=door.subtract(center).normalize(), u=tangent(axis), v=axis.cross(u);
        double cap=aperture(twin,layer);
        int rows=twin?13+layer:11, last=end(twin,layer)-1, index=0;
        double pitch=(PI-2*cap)/rows;
        double spin=(layer==0?1:-1)*(wave==1?-1:1)*(twin?.074:.056);
        double r0=signedRadius(twin,layer,tick-1), r1=signedRadius(twin,layer,tick);
        Range depth=out.along(center,center,axis);
        if(depth!=null && out instanceof Pilot p && r1>=0) {
            // Even a spinning chord stays beyond the smaller endpoint's
            // projection on its angular bisector.
            double distance=p.now.distanceTo(center), pad=p.before.distanceTo(p.now)+p.reach()+1e-6;
            if(distance-pad>r0*(1+BEVEL) || distance+pad<r1*(1-BEVEL)*cos(spin*.5)) return false;
        }
        for(int row=0;row<=rows;row++) {
            double polar=cap+row*pitch;
            double sinP=sin(polar), cosP=cos(polar);
            int count=max(1,(int)ceil(2*PI*sinP/pitch));
            double turn=2*PI/count;
            double bevel=1+BEVEL*sin(row*1.3+wave);
            if(depth!=null && depth.misses(r0*bevel*cosP,r1*bevel*cosP)) {
                index+=count;
                continue;
            }
            Vec3 ring=center.add(axis.scale(r1*bevel*cosP));
            Vec3 oldRing=center.add(axis.scale(r0*bevel*cosP));
            for(int i=0;i<count;i++) {
                double phase=row*.42+wave*.97+i*turn;
                Vec3 a=oldRing.add(radial(u,v,phase+min(tick-1,last)*spin,r0*bevel*sinP));
                Vec3 b=ring.add(radial(u,v,phase+min(tick,last)*spin,r1*bevel*sinP));
                if(out.bullet(a,b,layer,index++)) return true;
            }
        }
        return false;
    }
    static Vec3 radial(Vec3 u,Vec3 v,double angle,double size) {
        return u.scale(cos(angle)*size).add(v.scale(sin(angle)*size));
    }

    // The terminal pulse has two clear polar caps. Undulating belts cross
    // between them, alternating direction, independent of the pulse timer.
    static boolean belts(Vec3 center,Vec3 exit,boolean finale,int tick,Visitor out) {
        return belts(center,exit,finale,tick,beltEnd(finale),out);
    }
    static boolean belts(Vec3 center,Vec3 exit,boolean finale,int tick,int release,Visitor out) {
        Vec3 axis=exit.subtract(center).normalize(), u=tangent(axis), v=axis.cross(u);
        int rows=finale?7:5, count=finale?19:16;
        int orbit=min(tick,release), flight=tick-orbit;
        Range depth=flight==0?out.along(center,center,axis):null;
        double radius=finale?6:5;
        for(int j=0;j<rows;j++) {
            double omega=((j&1)==0?1:-1)*(finale?.108:.079);
            double polar=.70+(PI-1.4)*j/(rows-1.);
            double sinP=sin(polar), cosP=cos(polar);
            if(depth!=null && depth.misses((radius-BELT_WAVE)*cosP,(radius+BELT_WAVE)*cosP)) continue;
            for(int i=0;i<count;i++) {
                double angle=i*2*PI/count+j*.41+orbit*omega;
                double r=radius+BELT_WAVE*cos(3*angle+j);
                Vec3 normal=axis.scale(cosP).add(radial(u,v,angle,sinP));
                Vec3 a, b=center.add(normal.scale(r));
                if(flight==0) {
                    double last=radius+BELT_WAVE*cos(3*(angle-omega)+j);
                    a=center.add(axis.scale(last*cosP)).add(radial(u,v,angle-omega,last*sinP));
                } else {
                    // Preserve each belt's tangential velocity at release. The
                    // radial impulse makes all rows expand at the same speed.
                    double tangent=r*sinP*omega, speed=speed(finale);
                    Vec3 velocity=normal.scale(sqrt(speed*speed-tangent*tangent))
                            .add(radial(u,v,angle+PI/2,tangent));
                    a=b.add(velocity.scale(flight-1));
                    b=b.add(velocity.scale(flight));
                }
                if(out.bullet(a,b,j,i)) return true;
            }
        }
        return false;
    }

    // The wing sweeps along X, then Z. Each column has two helical
    // streams and a vertical core, with open lanes halfway between.
    static boolean weave(Vec3 from,Vec3 to,int wave,int tick,Visitor out) {
        Vec3 forward=wave==0?X:Z, side=wave==0?Z:X;
        Range across=out.along(from,to,side), height=out.along(from,to,UP);
        for(int lane=-3;lane<=3;lane++) {
            if(across!=null && across.misses(lane*10-HELIX_RADIUS,lane*10+HELIX_RADIUS)) continue;
            Vec3 shift=side.scale(lane*10);
            double sign=(lane&1)==0?1:-1;
            for(int j=-10;j<=10;j++) {
                double y=j*2;
                if(height!=null && height.misses(y,y)) continue;
                Vec3 offset=shift.add(0,y,0);
                double omega=sign*.115, angle=omega*tick+.63*j;
                for(int strand=0;strand<3;strand++) {
                    double size=strand==0?0:strand==1?HELIX_RADIUS:-HELIX_RADIUS;
                    Vec3 a=from.add(offset).add(radial(side,forward,angle-omega,size));
                    Vec3 b=to.add(offset).add(radial(side,forward,angle,size));
                    if(out.bullet(a,b,strand,out instanceof Pilot?lane*32+j:j)) return true;
                }
            }
        }
        return false;
    }
}
