package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One packet for all the flying petals. All vertices are camera-relative here. */
final class CometArt {
    private static final int MINT=0x45ffca, IVORY=0xfff7dd;
    private CometArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Shape s,Vec3 a,Vec3 b,double time,double opacity) {
        var salvo=CometVolley.decode(a,b,s.color());
        int rgb=s.color()&0xffffff;
        double age=s.width()-1+(time-floor(time));
        if(age<salvo.flight.ticks*.77)
            window(m,g,salvo,time,opacity);
        if(s.width()<=0) {
            // Project each future crossing exactly into the pilot's plane, leaving
            // the two opposing openings visible throughout the warning.
            double focus=min(1,.54+6/max(6,-age));
            for(var shot:salvo.flight.shots) {
                Vec3 p=salvo.crossing(shot);
                g.disc(p,.77,rgb,.57*focus*opacity);
                g.beam(p,p.subtract(salvo.axis.scale(.83)),.22,rgb,.84*focus*opacity);
                Vec3 start=salvo.point(shot,0);
                g.disc(start,.61,rgb,.67*opacity);
            }
            return;
        }
        for(var shot:salvo.flight.shots) {
            Vec3 head=salvo.point(shot,age);
            Vec3 prev=head;
            for(int n=1;n<=5;n++) {
                double tail=max(0,age-n/3.);
                Vec3 next=salvo.point(shot,tail);
                double fade=1-n/6.;
                g.beam(prev,next,.52*fade,rgb,.97*opacity*fade);
                if(n==1) m.beam(prev,next,.18,paint(IVORY,opacity));
                if(tail==0) break;
                prev=next;
            }
            g.star(head,.57,rgb,.9*opacity);
        }
    }

    private static int paint(int rgb,double alpha) {
        return rgb|((int)(255*alpha)<<24);
    }
    private static void window(KnightClient.Mesh m,Radiance g,CometVolley salvo,double time,double opacity) {
        Vec3 c=salvo.target.add(salvo.gap.scale(5));
        Vec3 last=null;
        for(int j=0;j<=28;j++) {
            double a=j*PI/14+time*.047;
            Vec3 radial=salvo.gap.scale(cos(a)).add(salvo.across.scale(sin(a)));
            Vec3 p=c.add(radial.scale(1.42));
            if(last!=null) {
                g.beam(last,p,.31,MINT,opacity);
                m.beam(last,p,.076,paint(MINT,.93*opacity));
            }
            if(j%7==0 && j<28) {
                g.star(p,.53,MINT,opacity);
                g.beam(p,p.add(radial.scale(.54)),.24,MINT,opacity);
            }
            last=p;
        }
        // Two chevrons point from the marked body location to the opening.
        for(int j=0;j<2;j++) {
            Vec3 tip=salvo.target.add(salvo.gap.scale(2.25+j*.78));
            Vec3 back=tip.subtract(salvo.gap.scale(.47));
            g.beam(back.add(salvo.across.scale(.45)),tip,.23,MINT,opacity);
            g.beam(back.subtract(salvo.across.scale(.45)),tip,.23,MINT,opacity);
        }
    }
}
