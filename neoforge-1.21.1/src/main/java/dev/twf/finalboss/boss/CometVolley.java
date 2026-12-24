package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarWatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** A braided cloud, parameterised along the dive axis. The clear sectors line up at
 * the locked pilot's plane even though the inner and outer ranks counter-rotate. */
final class CometVolley {
    record Shot(double radius,double angle,double delay,int turn) {}
    enum Flight {
        SUN(14,1.11,3.85,5,.57), SHADE(16,1.15,3.7,6,.49), RIDER(16,1.23,4.15,6,.49);

        final int ticks;
        final double hitRadius;
        final List<Shot> shots;

        Flight(int ticks,double hitRadius,double inner,int ranks,double gap) {
            this.ticks=ticks;
            this.hitRadius=hitRadius;
            List<Shot> rows=new ArrayList<>();
            for(int j=0;j<ranks;j++) {
                double radius=inner+2.5*j, arc=PI-2*gap;
                int intervals=(int)ceil(radius*arc/2.01);
                for(int i=0;i<=intervals;i++) {
                    double angle=gap+arc*i/intervals;
                    // Stagger both whole ranks and individual petals in depth.
                    double delay=2.4*cos(2*angle)+.85*(j-2);
                    for(int k=0;k<2;k++)
                        rows.add(new Shot(radius,angle+k*PI,delay,j%2==0?1:-1));
                }
            }
            shots=List.copyOf(rows);
        }
    }

    private static final Vec3 UP=new Vec3(0,1,0);
    final Flight flight;
    final Vec3 from,target,axis,gap,across;
    final double distance;
    final int turn,slot;

    // The high color byte carries the rank layout, handedness and eight possible gap bearings.
    CometVolley(Vec3 from,Vec3 target,Flight flight,int turn,int slot) {
        this.from=from;
        this.target=target;
        this.flight=flight;
        this.turn=turn;
        this.slot=slot&7;
        axis=target.subtract(from).normalize();
        distance=target.distanceTo(from);
        Vec3 right=UP.cross(axis).normalize();
        double theta=this.slot*PI/4;
        gap=right.scale(cos(theta)).add(axis.cross(right).scale(sin(theta)));
        across=axis.cross(gap);
    }
    int color(int rgb) {
        return rgb|((flight.ordinal()*16+(turn<0?8:0)+slot)<<24);
    }
    static CometVolley decode(Vec3 from,Vec3 target,int color) {
        return new CometVolley(from,target,Flight.values()[color>>>28],(color&0x8000000)==0?1:-1,color>>>24);
    }
    static Vec3 gap(Fx.Shape shape) {
        return decode(shape.a(),shape.b(),shape.color()).gap;
    }

    private double progress(double tick) {
        return (distance+15)*tick/flight.ticks-distance;
    }
    Vec3 point(Shot shot,double tick) {
        double depth=progress(tick)-shot.delay;
        double open=min(1,max(0,(depth+distance)/(distance-5)));
        double r=shot.radius*(.31+.69*open*open*(3-2*open));
        double angle=shot.angle+turn*shot.turn*depth*(.08+.00325*abs(depth));
        return target.add(axis.scale(depth)).add(gap.scale(r*cos(angle))).add(across.scale(r*sin(angle)));
    }
    Vec3 crossing(Shot shot) {
        return target.add(gap.scale(shot.radius*cos(shot.angle))).add(across.scale(shot.radius*sin(shot.angle)));
    }

    boolean intersects(Vec3 prev,Vec3 now,int age) {
        return intersects(prev,now,age,null,null,1);
    }
    boolean intersects(Vec3 prev,Vec3 now,int age,StarWatch watch,StarVolley group,double rate) {
        // Axial motion is linear. Reject ranks that cannot yet reach this pilot
        // before evaluating the curved part of each shot's path.
        double d0=progress(age-1)-prev.subtract(target).dot(axis);
        double d1=progress(age)-now.subtract(target).dot(axis);
        double pad=flight.hitRadius+(watch==null?0:StarWatch.MARGIN);
        double minDelay=min(d0,d1)-pad, maxDelay=max(d0,d1)+pad;
        Vec3[] pilot={prev,prev.lerp(now,1/3.),prev.lerp(now,2/3.),now};
        int index=0;
        for(Shot shot:flight.shots) {
            index++;
            if(shot.delay<minDelay || shot.delay>maxDelay) continue;
            Vec3 a=point(shot,age-1);
            for(int i=0;i<3;i++) {
                Vec3 b=point(shot,age-1+(i+1)/3.);
                if(AerialCast.crosses(pilot[i],pilot[i+1],a,b,flight.hitRadius)) return true;
                if(watch!=null) {
                    watch.sphere(group,index,pilot[i],pilot[i+1],a,b,flight.hitRadius);
                    if(i==2) watch.line(b,b.subtract(a).scale(3*rate),now,flight.hitRadius,
                            (flight.ticks-age)/rate,null);
                }
                a=b;
            }
        }
        return false;
    }
}
