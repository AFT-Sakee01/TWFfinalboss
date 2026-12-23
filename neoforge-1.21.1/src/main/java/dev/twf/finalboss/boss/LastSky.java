package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Every strand is one unbroken curve in the rider's frame. Only the section
 * close to a pilot or camera is evaluated. No projectile entities or packets. */
final class LastSky {
    static final int END=600, ARM=10;
    static final double HIT=.82, STEP=2.75;
    static final Band[] BANDS={
            new Band(0,113,0x49dbff,new Vec3(.92,.34,-.45),24,.83),
            new Band(146,325,0xc078ff,new Vec3(-.21,.86,.57),23,-.93),
            // No early pass. Send the charging pulse in advance of the 400th tick.
            new Band(380,380,0xff9255,new Vec3(.46,-.51,.94),22,1.16)
    };
    private LastSky() {}

    interface Visitor { boolean strand(Strand arc,int first,int last); }

    static final class Band {
        final Vec3 axis,u,v;
        final int start,rest,color;
        final double pitch,speed;
        Band(int start,int rest,int color,Vec3 axis,double pitch,double speed) {
            this.start=start;
            this.rest=rest;
            this.color=color;
            this.axis=axis.normalize();
            u=Starfall.tangent(this.axis);
            v=this.axis.cross(u);
            // Spacing grows on both transverse axes (1 / 1.51² strands per area).
            this.pitch=pitch*1.51;
            this.speed=speed;
        }

        // The first wave spreads from the rider. Dormant arcs are drawn tight
        // again in the half second before totality, then all three snap forward.
        double light(double age,double radius) {
            double front=min(1,(age-start-radius/32)/ARM);
            double power=max((rest-age)/9,(age-390)/ARM);
            // The denser short-range crystal vortex now fills the tower.
            // Leave one blue strand family crossing the bank, with the
            // violet and solar seams opening beyond it at the outer towers.
            double open=start==0?1:max(0,min(1,(radius-70)/12));
            return open*max(0,min(front,power));
        }
        double shift(double age) {
            return speed*(age-start+.61*max(0,age-400));
        }
        boolean visit(Vec3 from,Vec3 to,int age,double reach,Visitor out) {
            if(light(age,start==0?0:82)<=0) return false;
            double x=from.dot(u)-shift(age-1), dx=to.dot(u)-shift(age);
            double y=from.dot(v), dy=to.dot(v);
            double z=from.dot(axis), dz=to.dot(axis);
            int first=(int)floor((min(z,dz)-reach)/STEP), last=(int)ceil((max(z,dz)+reach)/STEP);
            // The spatial bins are only a lookup index. Independently offset
            // anchors and phases keep neighbouring folds out of formation.
            double range=reach+10, pad=range+pitch*.47;
            int imin=(int)ceil((min(x,dx)-pad)/pitch), imax=(int)floor((max(x,dx)+pad)/pitch);
            int jmin=(int)ceil((min(y,dy)-pad)/pitch), jmax=(int)floor((max(y,dy)+pad)/pitch);
            for(int i=imin;i<=imax;i++) for(int j=jmin;j<=jmax;j++) {
                long seed=(long)i*73856093 ^ (long)j*19349663 ^ (start+31)*83492791L;
                seed=(seed^(seed>>>30))*0xbf58476d1ce4e5b9L;
                seed=(seed^(seed>>>27))*0x94d049bb133111ebL;
                seed^=seed>>>31;
                double a=(i+((seed&65535)/65536.-.5)*.94)*pitch;
                double b=(j+(((seed>>>16)&65535)/65536.-.5)*.94)*pitch;
                if(a<min(x,dx)-range || a>max(x,dx)+range || b<min(y,dy)-range || b>max(y,dy)+range)
                    continue;
                if(out.strand(new Strand(this,a,b,seed),first,last)) return true;
            }
            return false;
        }
    }

    static final class Strand {
        final Band band;
        final double x,y,phase,turn;
        Strand(Band band,double x,double y,long seed) {
            this.band=band;
            this.x=x;
            this.y=y;
            phase=((seed>>>32)&65535)*PI/32768;
            turn=(seed>>>48)*PI/32768;
        }
        Vec3 point(int knot,int tick) {
            double s=knot*STEP, t=tick-band.start+.58*max(0,tick-400);
            double a=s*(.077+.018*sin(turn))+phase-t*.063;
            double b=s*(.124+.027*cos(phase))+turn+t*.074;
            double across=x+band.shift(tick)+8.1*sin(a)+1.73*cos(b*2.13);
            double rise=y+7.8*cos(b+1.12*sin(a))+1.67*sin(a*3.37+turn);
            Vec3 u=band.u,v=band.v,n=band.axis;
            return new Vec3(n.x*s+u.x*across+v.x*rise,n.y*s+u.y*across+v.y*rise,n.z*s+u.z*across+v.z*rise);
        }
    }

    static boolean hit(Vec3 from,Vec3 to,Vec3 origin,int age) {
        if(age<ARM || age>=END) return false;
        Vec3 end=to.subtract(origin);
        Vec3 start=from.distanceToSqr(to)>64*64?end:from.subtract(origin);
        double distance=end.length();
        for(var band:BANDS) {
            if(band.light(age,distance)<1) continue;
            if(band.visit(start,end,age,HIT,(arc,first,last)->{
                Vec3 a=arc.point(first,age-1), b=arc.point(first,age);
                for(int j=first+1;j<=last;j++) {
                    Vec3 c=arc.point(j,age-1), d=arc.point(j,age);
                    if(LastThread.crosses(start,end,a,c,b,d,HIT)) return true;
                    a=c;
                    b=d;
                }
                return false;
            })) return true;
        }
        return false;
    }
}
