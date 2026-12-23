package dev.twf.finalboss.boss;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The same two or three polylines carry both the sweep and its departing wake. */
final class RiftWallArt {
    private RiftWallArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Shape s,Vec3 a,Vec3 b,double time,double opacity) {
        int wave=(int)s.width()/64;
        boolean enhanced=s.color()==RiftWall.ROSE;
        var plane=new RiftWall.Plane(enhanced,wave);
        var whips=new RiftWall.Whips(plane,a,b);
        double age=(int)s.width()%64-1+time-floor(time);
        if(age<=plane.cross) {
            aperture(g,b,plane,2.04,time*.047,opacity);
            Vec3 d=b.subtract(a).normalize();
            g.beam(a.add(d.scale(.75)),b,.11,RiftWall.MINT,.68*opacity);
            g.star(a.lerp(b,.26+.74*((time*.083)%1)),.46,RiftWall.MINT,opacity);
        }
        lash(m,g,whips,Vec3.ZERO,null,age,opacity);
    }

    static void lash(KnightClient.Mesh m,Radiance g,RiftWall.Whips whip,Vec3 eye,AABB bounds,double t,double opacity) {
        RiftWall.Plane plane=whip.plane;
        if(t<5) return;
        boolean active=t>=plane.wind;
        double draw=min(1,(t-5)/(plane.wind-5.));
        for(int i=0;i<whip.knots.length;i++) {
            int rgb=plane.enhanced?(i==0?RiftWall.ROSE:i==1?0xbc83ff:0xff9b55):i==0?RiftWall.GOLD:0xff7858;
            Vec3[] knots=whip.knots[i];
            Vec3 pos=whip.offset(i,t);
            Vec3 trail=whip.offset(i,t-1.72).subtract(pos).scale(.5);
            double run=(i%2==0?1:-1)*(.069*t-.44*i);
            if(!active) g.star(pos.subtract(eye),1.6,rgb,opacity);
            // A moving kink of light takes the place of discrete points.
            for(int j=1;j<knots.length;j++) {
                double mid=(j-.5-RiftWall.Whips.HALF)/RiftWall.Whips.HALF;
                if(abs(mid)>draw) continue;
                Vec3 a=pos.add(knots[j-1]),b=pos.add(knots[j]);
                if(bounds!=null) {
                    Vec3 first=a;
                    if(!bounds.contains(a)) {
                        a=bounds.clip(first,b).orElse(null);
                        if(a==null) continue;
                    }
                    if(!bounds.contains(b)) {
                        b=bounds.clip(b,first).orElse(null);
                        if(b==null) continue;
                    }
                }
                a=a.subtract(eye);
                b=b.subtract(eye);
                if(max(a.dot(g.look),b.dot(g.look))<0) continue;
                double near=min(a.length(),b.length());
                double power=opacity*min(1,near*.38)*min(1,8*(1-abs(mid)));
                double glint=pow(.5+.5*cos(mid*5.6-run*5),7);
                if(active) {
                    double width=.53+.32*glint;
                    m.beam(a,b,.51,((int)(145*power)<<24)|rgb);
                    // Radiance.stroke is symmetric. Offset it by the half-width
                    // so even the leading edge stays behind the live filament.
                    g.stroke(a.add(trail),b.add(trail),trail,trail,rgb,rgb,power*.43,power*.43);
                    g.beam(a,b,width*2.15,rgb,power*.79);
                    g.beam(a,b,width*.59,0xfff4e9,power*(.84+.16*glint));
                } else {
                    g.beam(a,b,.37+.57*glint,rgb,power*(.34+draw*.52));
                    // A short reflection of the crossing appears over the actual lock.
                    // It follows the curve and burns away at release.
                    if(abs(mid)<.33) {
                        Vec3 focus=whip.lock.subtract(eye);
                        g.beam(focus.add(knots[j-1]),focus.add(knots[j]),.185,rgb,
                                min(1,(.33-abs(mid))*7)*power*.74*draw);
                    }
                }
            }
        }
    }

    private static void aperture(Radiance g,Vec3 c,RiftWall.Plane plane,double r,double spin,double alpha) {
        Vec3 last=c.add(plane.lateral(cos(spin)*r,sin(spin)*r));
        for(int i=1;i<=36;i++) {
            double angle=spin+i*PI/18;
            Vec3 point=c.add(plane.lateral(cos(angle)*r,sin(angle)*r));
            g.beam(last,point,.26,RiftWall.MINT,alpha);
            if(i%9==0) {
                Vec3 arrow=c.lerp(point,.66);
                g.beam(last,arrow,.19,RiftWall.MINT,alpha);
                g.beam(arrow,c.add(plane.lateral(cos(angle+PI/18)*r,sin(angle+PI/18)*r)),.19,RiftWall.MINT,alpha);
                g.star(point,.41,RiftWall.MINT,alpha);
            }
            last=point;
        }
    }
}
