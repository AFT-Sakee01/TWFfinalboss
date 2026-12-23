package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;
import static dev.twf.finalboss.boss.LastLoom.*;

/** The rider sends light up into eight emblems. Thin unpowered filaments
 * carry no damage. Only the moving, white-edged electric fronts do. */
final class LastLoomArt {
    private static final int[] HUE={0x5edaff,0xc883ff,0xffae42};
    private static final int[] INK={0x163c94,0x58209a,0xb3412c};
    private static final int WHITE=0xf6ffff;
    private LastLoomArt() {}

    private static double unit(double t) { return max(0,min(1,t)); }
    private static int paint(int color,double power) { return ((int)(unit(power)*255)<<24)|color; }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 crown,Vec3 eye,double age,double opacity) {
        int tick=(int)ceil(age);
        if(age<START || tick>=LastSky.END || opacity<=0) return;
        Frame f=frame(tick);
        double partial=1+age-tick;
        Vec3 center=crown.subtract(eye);
        if(age>66) for(Wire wire:f.wires) arc(m,g,center,wire,age,partial,opacity);
        for(int i=0;i<NODES;i++) {
            Vec3 p=center.add(f.prev[i].lerp(f.knots[i],partial));
            int type=kind(i);
            double opening=(age-START-i*1.05)/10;
            double t=flash(i,age+.5);
            if(opening>0 && opening<1.5) feed(g,center,p,opening,HUE[type],opacity);
            if(t<0 && t>=-10) feed(g,center,p,1+t*.1,HUE[type],opacity*.84);
            if(opening<.92 || p.dot(g.look)<.5) continue;
            double light=opacity*unit((opening-.92)*3.4)*unit((p.length()-1)/3);
            if(light>.01) emblem(m,g,p,type,age,t,light);
        }
    }

    // A charging packet travels out from the actual shield, with no
    // permanent spokes through the knight or the pilot's crosshair.
    private static void feed(Radiance g,Vec3 center,Vec3 p,double v,int tint,double opacity) {
        Vec3 d=p.subtract(center);
        Vec3 side=new Vec3(-d.z,0,d.x).normalize();
        Vec3 last=null;
        for(int i=0;i<=9;i++) {
            double u=unit(v-i*.049), bend=4*u*(1-u);
            Vec3 next=center.lerp(p,u).add(side.scale(5*bend)).add(0,5*bend,0);
            double light=opacity*unit((next.length()-1)*.46)*unit((1.5-v)*2);
            if(last!=null) g.beam(last,next,.36-i*.027,i<3?WHITE:tint,light*(1-i*.093));
            else g.star(next,.95,tint,light*.82);
            last=next;
            if(u==0) break;
        }
    }

    private static Vec3 radial(Vec3 x,Vec3 y,double t) {
        return x.scale(cos(t)).add(y.scale(sin(t)));
    }

    private static void emblem(KnightClient.Mesh m,Radiance g,Vec3 p,int type,double age,double t,double light) {
        int tint=HUE[type];
        double flash=unit(1-abs(t)/3.8), charge=t<0?unit(1+t*.1):0;
        double size=min(.085*p.length(),(1.25+min(1.9,p.length()*.006))*(1+.23*charge+.33*flash));
        Vec3 x=g.left.scale(size), y=g.up.scale(size);
        double power=light*(.69+.21*charge+.1*flash);
        int shade=paint(INK[type],power);
        if(type==1) {
            // A solid crescent with a hairline luminous inner rim.
            double a=.41+.24*sin(.06*age);
            Vec3 axis=radial(x,y,a), up=radial(x,y,a+PI/2);
            Vec3 l=p.subtract(up), r=l;
            for(int j=1;j<=12;j++) {
                double theta=PI*j/12;
                Vec3 edge=p.add(up.scale(-cos(theta)));
                Vec3 b=edge.add(axis.scale(sin(theta))), c=edge.add(axis.scale(.36*sin(theta)));
                m.quad(l,b,c,r,shade);
                g.beam(l,b,size*.26,tint,power);
                g.beam(r,c,size*.10,WHITE,power*.74);
                l=b; r=c;
            }
        } else {
            // Four long star points, or eight teeth surrounding a solar eye.
            int rays=type==0?4:8;
            double spin=type==0?.24*sin(.044*age):age*.052;
            for(int j=0;j<rays;j++) {
                double a=spin+j*2*PI/rays;
                Vec3 tip=radial(x,y,a);
                Vec3 l=p.add(radial(x,y,a-PI/rays).scale(type==0?.26:.51));
                Vec3 r=p.add(radial(x,y,a+PI/rays).scale(type==0?.26:.51));
                Vec3 end=p.add(tip.scale(type==0?1.19:j%2==0?1:.78));
                m.quad(p,l,end,r,shade);
                g.beam(l,end,size*.15,tint,power);
                g.beam(end,r,size*.09,WHITE,power*.71);
                if(type==2) g.beam(l,r,size*.22,tint,power);
            }
        }
        g.disc(p,size*(.54+.91*charge),tint,power*.83);
        if(flash>0) g.star(p,2.84*size,tint,light*flash);
    }

    private static void arc(KnightClient.Mesh m,Radiance g,Vec3 center,Wire w,double age,double partial,double opacity) {
        int type=kind(w.source), tint=HUE[type], end=HUE[kind(w.target)];
        // The arc unfurls from its source. Contract the glow near the camera
        // and increase distant width just enough to keep the sky legible.
        Vec3 last=null, wing=null;
        for(int i=0;i<=STEPS;i++) {
            double u=i/(double)STEPS;
            double open=unit((age-66-10*u)*.31);
            if(open==0) break;
            Vec3 p=center.add(w.before[i].lerp(w.now[i],partial));
            Vec3 tangent=w.now[min(i+1,STEPS)].subtract(w.now[max(0,i-1)]);
            Vec3 side=tangent.cross(p);
            if(side.lengthSqr()<1.e-7) side=g.left;
            else side=side.normalize();
            if(wing!=null && side.dot(wing)<0) side=side.reverse();
            if(last!=null && (p.dot(g.look)>.5 || last.dot(g.look)>.5)) {
                int phase=w.phase(i-1);
                boolean on=w.live(i-1);
                double warn=phase<0?unit(1+phase/8.):0;
                double glow=on?1:phase<0?warn*.56:unit(1-(phase-w.hold)/4.)*.42;
                double glint=.5+.5*sin(age*.23-u*10+w.source*2.4);
                double width=(on?.69:.16+.13*glow)+min(.44,p.length()*.0018);
                double light=opacity*open*(on?.88:.22+.097*glint+.6*glow);
                strip(m,g,last,p,wing,side,width,on?INK[type]:0,
                        on?tint:mix(tint,end,i-1),on?tint:mix(tint,end,i),light);
                if(on && phase==0) g.star(p,.97,tint,light*unit((p.length()-1)*.52));
            }
            last=p;
            wing=side;
        }
    }

    private static int mix(int a,int b,int i) {
        int j=STEPS-i;
        return ((a>>16)*j+(b>>16)*i)/STEPS<<16 |
                ((a>>8&255)*j+(b>>8&255)*i)/STEPS<<8 |
                ((a&255)*j+(b&255)*i)/STEPS;
    }

    private static void strip(KnightClient.Mesh m,Radiance g,Vec3 a,Vec3 b,Vec3 x,Vec3 y,
                              double width,int ink,int tint,int endTint,double light) {
        double da=a.dot(g.look)-.5, db=b.dot(g.look)-.5;
        if(da<0) a=a.lerp(b,da/(da-db));
        if(db<0) b=b.lerp(a,db/(db-da));
        double l=unit((a.length()-.59)*.66), r=unit((b.length()-.59)*.66);
        x=x.scale(min(a.length()*.061,width)*l);
        y=y.scale(min(b.length()*.061,width)*r);
        if(ink!=0) {
            // The opaque bevel is set back from the hot moving centre.
            Vec3 start=a.scale(1.001), end=b.scale(1.001), u=x.scale(.71), v=y.scale(.71);
            m.quad(start.add(u),end.add(v),end.subtract(v),start.subtract(u),paint(ink,.71*light*min(l,r)));
            g.stroke(a,b,x.scale(.26),y.scale(.26),WHITE,WHITE,light*l,light*r);
            if(g.intensity>0 && g.spread>0) {
                double bloom=1.84*g.spread;
                g.stroke(a,b,x.scale(bloom),y.scale(bloom),tint,tint,.39*l*light*g.intensity,.39*r*light*g.intensity);
            }
        }
        g.stroke(a,b,x,y,tint,endTint,light*l,light*r);
    }
}
