package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Floating cut mirrors, refracted pilot rays and the spectral flash share one path. */
final class PrismArt {
    private PrismArt() {}
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int ICE=0xbaffff, INDIGO=0x6856ff, GOLD=0xffcd71, WHITE=0xfffaff;

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Shape s,Vec3 a,Vec3 b,float time,double alpha) {
        int hue=s.color()&0xffffff;
        boolean second=hue==PrismCast.ROSE;
        double age=(s.color()>>>24)+time-floor(time);
        double dt=age-PrismCast.STRIKE, formed=age-PrismCast.MIRRORS;
        double fade=alpha*sat((PrismCast.FADE-dt)/8), heat=sat((dt+12)/12), flash=dt<0?0:exp(-.33*dt);
        if (fade<=.01) return;
        Vec3[] p=PrismCast.route(a,b,(int)s.width(),second);
        int count=p.length-2;
        for (int i=0;i<count;i++)
            mirror(m,g,p[i],time*.063+i*2.4,hue,fade*sat((formed+1)/3),heat,flash);
        // Finish the entire pilot circuit by tick 10, even on the eleven-mirror roof.
        double perLeg=4./(count+1);
        for (int i=0;i<=count;i++) {
            double travel=sat(formed/perLeg-i);
            if (travel<=0) break;
            Vec3 start=p[i], end=start.lerp(p[i+1],travel);
            int color=i==count?GOLD:hue;
            double power=fade*(i==count?1:.85);
            Vec3 axis=end.subtract(start).normalize(), side=axis.cross(UP);
            double w=PrismCast.width(second);
            // The two outer filaments enclose the actual projected hit width.
            Vec3 rim=side.scale(w);
            g.stroke(start,end,rim,rim,color,color,power*(.068+.08*heat+.34*flash),
                    power*(.068+.08*heat+.34*flash));
            for (int sign:new int[]{-1,1}) {
                Vec3 edge=side.scale(sign*w);
                int split=sign<0?INDIGO:second?GOLD:PrismCast.ROSE;
                g.beam(start.add(edge),end.add(edge),.052+.085*heat,split,power*(.61+.29*heat));
                if (flash>.04) {
                    Vec3 offset=edge.scale(.32+.58*(1-flash)).add(0,sign*(1-flash)*.55,0);
                    g.beam(start.add(offset),end.add(offset),.54*flash,split,flash*power);
                }
            }
            g.beam(start,end,.44+.49*heat+1.01*flash,color,power*(.29+.17*heat+.37*flash));
            g.beam(start,end,.112+.12*heat+.58*flash,WHITE,power);
            m.beam(start,end,.045+.066*heat+.22*flash,ink(i==count?GOLD:ICE,.92*power));
            double pulse=(formed-i*perLeg)*.14;
            pulse-=floor(pulse);
            Vec3 tip=start.lerp(end,travel<1?1:pulse);
            g.beam(tip.subtract(axis.scale(min(2.3,tip.distanceTo(start)))),tip,.31,WHITE,power);
            g.star(tip,.49+.48*heat,WHITE,power);
            if (i==count && travel==1) g.star(end,1.48+2*flash,GOLD,power);
        }
    }

    private static void mirror(KnightClient.Mesh m,Radiance g,Vec3 p,double turn,int hue,
                               double fade,double heat,double flash) {
        double size=.78+.15*heat+.28*flash;
        Vec3 top=p.add(0,1.82*size,0), base=p.add(0,-.9*size,0);
        Vec3 prev=p.add(PatternGeometry.radial(turn,.64*size));
        for (int i=1;i<=6;i++) {
            Vec3 next=p.add(PatternGeometry.radial(turn+i*PI/3,.64*size));
            int face=i%3==0?0x252056:i%3==1?INDIGO:hue;
            m.quad(prev,next,top,top,ink(face,.9*fade));
            m.quad(next,prev,base,base,ink(i%2==0?0x151832:0x403691,.95*fade));
            m.beam(prev,next,.07,ink(GOLD,fade));
            g.beam(prev,top,.095,ICE,.86*fade);
            if ((i&1)==0) {
                Vec3 wing=p.add(next.subtract(p).scale(1.65)).add(0,.44,0);
                m.beam(wing,next,.084,ink(GOLD,fade));
                g.star(wing,.42,hue,fade);
                if (flash>.03) {
                    Vec3 spark=p.add(next.subtract(p).scale(2+7*(1-flash))).add(0,3*(1-flash),0);
                    g.beam(wing,spark,.2*flash,WHITE,fade*flash);
                }
            }
            prev=next;
        }
        g.disc(p,1.69*size,hue,fade*(.37+.31*heat));
        g.star(top,.94+heat+2.6*flash,ICE,fade);
        g.beam(base,top,.26+.52*flash,WHITE,fade);
    }

    private static double sat(double x) { return max(0,min(1,x)); }
    private static int ink(int color,double alpha) { return color|((int)(255*sat(alpha))<<24); }
}
