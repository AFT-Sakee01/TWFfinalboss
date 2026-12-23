package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Thin auroral seams, each with a white-hot cutting edge and a broad, fading
 * wake. Reconstruct from the server's endpoints even at fractional render times. */
final class LastSkyArt {
    private LastSkyArt() {}
    private static double unit(double x) { return max(0,min(1,x)); }

    // The only mint light flows into the eye of the storm. It follows
    // the temporary passage without drawing a plane or covering the HUD.
    private static void guide(Radiance g,Vec3 a,Vec3 b,double t,double opacity) {
        Vec3 dir=b.subtract(a).normalize();
        Vec3 x=Starfall.tangent(dir), y=dir.cross(x);
        Vec3 prev=null,edge=null;
        double last=0;
        for(int i=0;i<=20;i++) {
            double u=i/20., theta=7*u-.39*t, bend=sin(PI*u);
            Vec3 curl=x.scale(cos(theta)).add(y.scale(sin(theta)));
            Vec3 point=a.lerp(b,u).add(curl.scale(.27*bend));
            Vec3 side=dir.cross(point);
            double flow=unit(1-abs(u-.053*t)*3);
            Vec3 wing=(side.lengthSqr()<1.e-6?x:side.normalize()).scale(.12+.24*flow);
            double light=opacity*bend*unit((LastChorus.GUIDE_TICKS+1-t)/4)*unit((point.length()-.65)*.85)
                    *unit(point.dot(g.look)*1.8)*(.31+.64*flow);
            if(prev!=null) {
                g.stroke(prev,point,edge,wing,LastChorus.MINT,LastChorus.MINT,last,light);
                g.stroke(prev,point,edge.scale(.26),wing.scale(.26),0xb2fff1,0xb2fff1,last*.62,light*.62);
            }
            prev=point;
            edge=wing;
            last=light;
        }
    }

    static void draw(KnightClient.Mesh mesh,Radiance g,Vec3 origin,Vec3 eye,double age,double opacity,Fx.Frame frame) {
        if(age<0 || age>=LastSky.END || opacity<=0) return;
        Fx.Shape gate=null,refuge=null;
        for(var s:frame.shapes()) {
            if(s.kind()==Fx.Kind.SKY_GATE) gate=s;
            if(s.kind()==Fx.Kind.SKY_SPHERE && s.color()==LastChorus.MINT) refuge=s;
        }
        int tick=(int)ceil(age);
        int start=LastChorus.at(tick).start();
        final var lane=tick-start<=LastChorus.GUIDE_TICKS?gate:null;
        if(lane!=null) guide(g,lane.a().subtract(eye),lane.b().subtract(eye),age-start,opacity);
        final var safe=refuge;
        Vec3 relative=eye.subtract(origin);
        double draw=46-10*unit((age-390)*.1);
        for(var band:LastSky.BANDS) band.visit(relative,relative,tick,draw,(arc,first,last)->{
            Vec3 prev=null,edge=null,trail=null;
            double lastAlpha=0;
            for(int i=first;i<=last;i++) {
                Vec3 a=arc.point(i,tick-1), b=arc.point(i,tick);
                Vec3 point=a.lerp(b,1+age-tick);
                Vec3 q=point.subtract(relative);
                double distance=q.length(), light=band.light(age,point.length());
                double alpha=opacity*unit((draw-distance)/13)*unit((distance-.6)*.52)
                        *unit((q.dot(g.look)+3)*.29)*light*min(1,21/max(1,distance));
                if(alpha>0 && safe!=null) {
                    Vec3 world=origin.add(point);
                    if(world.distanceToSqr(safe.a())<=safe.width()*safe.width()
                            || lane!=null && LastChorus.passage(lane.a(),lane.b(),world,tick-start)) alpha=0;
                }
                Vec3 back=a.subtract(b);
                double pulse=.5+.5*cos(.43*i-.23*age+arc.phase);
                Vec3 wake=back.scale(.44+.47*pulse);
                Vec3 normal=band.axis.cross(q);
                normal=normal.lengthSqr()<1.e-7?g.up:normal.normalize();
                Vec3 wing=normal.scale(min(distance*.06,.32+.22*pulse));
                if(prev!=null && max(lastAlpha,alpha)>.008) {
                    g.stroke(prev,q,trail,wake,band.color,band.color,lastAlpha*.18,alpha*.18);
                    g.stroke(prev,q,edge,wing,band.color,band.color,lastAlpha*.64,alpha*.64);
                    if(light>=1) g.stroke(prev,q,edge.scale(.24),wing.scale(.24),
                            0xf6ffff,0xf6ffff,lastAlpha*.75,alpha*.75);
                }
                prev=q;
                edge=wing;
                trail=wake;
                lastAlpha=alpha;
            }
            return false;
        });
    }
}
