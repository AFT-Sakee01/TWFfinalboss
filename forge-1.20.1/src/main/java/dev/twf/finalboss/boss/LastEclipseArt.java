package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Distant light above the tower. Damage cues and their trajectories belong to the live volleys. */
final class LastEclipseArt {
    private static final int CYAN=0x56e6ff, VIOLET=0xab68ff, SUN=0xffad35, FIRE=0xff482d;
    private static final double TURN=2*PI;
    private static final Vec3 UP=new Vec3(0,1,0);
    private LastEclipseArt() {}

    private static double unit(double t) { return max(0,min(1,t)); }
    private static double ease(double t) {
        t=unit(t);
        return t*t*(3-2*t);
    }
    private static Vec3 around(Vec3 o,double a,double r,double h) {
        return o.add(r*cos(a),h,r*sin(a));
    }
    private static void veil(Radiance g,Vec3 a,Vec3 b,Vec3 side,int color,double power) {
        if(a.dot(g.look)<0 && b.dot(g.look)<0) return;
        double fade=unit((min(a.length(),b.length())-2)/10);
        if(fade>0) g.ribbon(a,b,side.scale(fade),color,power*fade);
    }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 c,Vec3 crown,double age,int stage,int hue,double alpha) {
        double t=age-(stage==4?400:stage*80);
        double rise=ease(t/14);
        if(stage<3) {
            double a=alpha*rise*ease((80-t)/12);
            if(stage==0) pennants(g,crown,t,hue,a);
            else if(stage==1) portals(g,crown,t,hue,a);
            else dial(g,crown,t,hue,a);
        } else eclipse(m,g,c,crown,age,alpha);
        // A pulse runs across the high vault at every change of the tower's light.
        if(t<24) {
            double r=t*t*.57;
            Vec3 pole=crown.add(0,t*1.07,0);
            double power=alpha*unit(t*.45)*unit(1-t/24);
            g.ring(pole,r,1+r*.014,hue,power*.70);
            if(stage==4) g.ring(pole,r*.64,.6+r*.008,CYAN,power*.65);
        }
    }

    // Four long silk banners opening above the charge. The folded edges move with the wind.
    private static void pennants(Radiance g,Vec3 c,double t,int hue,double alpha) {
        for(int i=0;i<4;i++) {
            double az=i*PI/2+t*.018;
            Vec3 prev=c, edge=UP;
            for(int j=1;j<=20;j++) {
                double u=j/20.;
                double fold=sin(12*u-t*.2);
                Vec3 p=around(c,az+u*.86+fold*.045,94*u*ease(t/20),
                        9*sin(PI*u)+u*(18+5*fold));
                Vec3 next=UP.scale(1+10*u+2*abs(fold));
                double a=alpha*(1-u);
                g.stroke(prev,p,edge,next,hue,VIOLET,.48*a,.41*a);
                g.beam(prev,p,.56,hue,.8*a);
                if((j&1)==0) g.star(p,.53+1.6*u,CYAN,a*.77);
                prev=p; edge=next;
            }
        }
    }

    // The banner canopy unzips into tall, jagged paired seams. Their roots remain at the crown.
    private static void portals(Radiance g,Vec3 c,double t,int hue,double alpha) {
        for(int i=0;i<6;i++) {
            double az=i*TURN/6-.008*t;
            double r=(32+9*(i%2))*ease(t/16);
            Vec3 pivot=around(c,az,r,24);
            Vec3 side=new Vec3(-sin(az),0,cos(az));
            Vec3 prev=c;
            for(int j=1;j<=12;j++) {
                double u=j/12.;
                Vec3 p=c.lerp(pivot,u).add(0,-14*sin(PI*u),0);
                g.beam(prev,p,.47,VIOLET,.54*alpha);
                prev=p;
            }
            for(int sign=-1;sign<=1;sign+=2) {
                prev=pivot.add(0,-21,0);
                for(int j=1;j<=14;j++) {
                    double u=j/14.;
                    double d=sin(u*PI)*(5+1.3*sin(2.5*j+t*.09)+.9*cos(i+j*11));
                    Vec3 p=pivot.add(0,42*u-21,0).add(side.scale(d*sign));
                    g.beam(prev,p,.68,hue,alpha*.74);
                    veil(g,prev,p,side.scale(4.3),VIOLET,.25*alpha);
                    prev=p;
                }
            }
            g.star(pivot,1.9,hue,alpha);
        }
    }

    private static void dial(Radiance g,Vec3 c,double t,int hue,double alpha) {
        double r=51*ease(t/15);
        Vec3 pole=c.add(0,18,0);
        g.ring(pole,r,.59,hue,.63*alpha);
        for(int i=0;i<48;i++) {
            double a=i*TURN/48-.011*t;
            boolean hour=i%4==0;
            Vec3 p=around(pole,a,r,0);
            g.beam(p,around(pole,a,r-(hour?6:2),0),hour?1.1:.57,hue,alpha*.77);
            if(hour) g.star(p,1.37,VIOLET,.84*alpha);
        }
        for(int i=0;i<3;i++) {
            Vec3 prev=c;
            for(int j=1;j<=27;j++) {
                double u=j/27.;
                Vec3 p=around(c,i*TURN/3+t*.058-u*3.45,r*u,18*u);
                g.beam(prev,p,.2+.59*u,hue,.68*alpha);
                veil(g,prev,p,UP.scale(4*u),VIOLET,.35*alpha);
                prev=p;
            }
        }
    }

    private static void eclipse(KnightClient.Mesh m,Radiance g,Vec3 c,Vec3 crown,double age,double alpha) {
        double approach=ease((age-300)/25), contact=ease((age-344)/56);
        double fall=ease((age-540)/60);
        double gap=39*approach*(1-contact);
        double impact=pow(unit(1-(age-400)/24),2);
        double a=(age-300)*.026;
        Vec3 pole=c.add(0,16.75+approach*(34-23*fall),0);
        double amp=alpha*approach;
        if(age<400) {
            // The two open orbital arcs are the star shell. Its poles meet at the final bell.
            double shell=approach*(38-22*contact);
            for(int i=0;i<3;i++) {
                double az=i*TURN/3+a;
                Vec3 prev=around(pole,az,shell,0);
                for(int j=1;j<=36;j++) {
                    double u=j*TURN/36;
                    Vec3 p=around(pole,az,shell*cos(u),shell*.73*sin(u));
                    g.beam(prev,p,.45,VIOLET,.53*amp);
                    if(j%6==2) g.star(p,1.2,CYAN,.69*amp);
                    prev=p;
                }
            }
            for(int sign=-1;sign<=1;sign+=2) {
                Vec3 body=around(pole,a,gap*sign,sign*gap*.35*sin(2*a));
                int hue=sign>0?SUN:CYAN;
                Vec3 prev=crown;
                for(int j=1;j<=24;j++) {
                    double u=j/24.;
                    Vec3 p=around(crown.lerp(body,u),a+sign*(1.1+2.1*u),sin(u*PI)*gap*.8,0);
                    g.beam(prev,p,.81,hue,.58*amp);
                    veil(g,prev,p,UP.scale(3.1),VIOLET,.19*amp);
                    prev=p;
                }
                body(m,g,body,approach*(9+6*contact),age,sign,amp*(1-.35*contact));
            }
        } else {
            double r=15+impact*4.5+fall*7;
            body(m,g,pole,r,age,0,alpha);
            // Plasma funnels from the broken star into the knight. At the end the
            // lower limb descends almost to the roof and the crown folds back in.
            for(int i=0;i<6;i++) {
                double az=i*TURN/6+age*.034+fall*PI;
                int hue=(i&1)==0?FIRE:VIOLET;
                Vec3 prev=crown;
                for(int j=1;j<=18;j++) {
                    double u=j/18.;
                    double curl=sin(PI*u);
                    Vec3 p=around(crown.lerp(pole,u),az+u*3.2,r*u+(8+19*fall)*curl,0);
                    double light=alpha*(.63+.18*sin(13*u+age*.11));
                    g.beam(prev,p,.69+.35*fall,hue,light);
                    veil(g,prev,p,UP.scale(1+curl*5),hue,.35*light);
                    prev=p;
                }
            }
            for(int i=0;i<8;i++) {
                Vec3 prev=around(pole,a+i*PI/4,r,0);
                for(int j=1;j<=16;j++) {
                    double u=j/16.;
                    double az=a+i*PI/4-u*(1.3+fall);
                    Vec3 p=around(pole,az,r+(127-50*fall)*u,u*(22+17*cos(i+age*.07)));
                    int hue=i%2==0?FIRE:VIOLET;
                    veil(g,prev,p,UP.scale(3+10*u),hue,.34*alpha*(1-u));
                    g.beam(prev,p,.77,hue,.55*alpha*(1-u));
                    prev=p;
                }
            }
        }
    }

    // Plane normal follows the eye so the eclipse remains circular from each distant tower.
    // Clamp its apparent size and fade when a player flies through the celestial body.
    private static void body(KnightClient.Mesh m,Radiance g,Vec3 c,double radius,double t,int kind,double alpha) {
        double d=c.length();
        double r=min(radius,d*.48);
        alpha*=unit((d-6)/(radius+5));
        if(r<.4 || alpha<.01 || c.dot(g.look)<0) return;
        Vec3 n=c.normalize(), x=abs(n.y)<.999?n.cross(UP).normalize():g.left, y=x.cross(n).normalize();
        int shade=kind==0?0x170936:kind>0?0xa92d12:0x153173;
        // Looking down from above, keep the knight and any threats underneath visible.
        int dark=shade|((int)(alpha*(kind==0?176:118)*unit(n.y+1))<<24);
        double spin=t*.023;
        Vec3 prev=x.scale(r*cos(spin)).add(y.scale(r*sin(spin)));
        for(int i=1;i<=48;i++) {
            double a=i*TURN/48+spin;
            Vec3 v=x.scale(r*cos(a)).add(y.scale(r*sin(a)));
            if(i%2==0) {
                Vec3 before=x.scale(r*cos(a-TURN/24)).add(y.scale(r*sin(a-TURN/24)));
                m.quad(c,c.add(before),c.add(prev),c.add(v),dark);
            }
            int hue=kind<0?CYAN:kind>0?SUN:i<=24?FIRE:VIOLET;
            double light=kind<0?alpha*(.12+.87*unit(sin(a-t*.011)+.16)):alpha;
            double wave=1.09+.07*cos(i*2.3+t*.09)+.06*sin(a*6-t*.12);
            g.stroke(c.add(prev),c.add(v),prev.scale(.32),v.scale(.32),hue,hue,.58*light,.58*light);
            g.beam(c.add(prev),c.add(v),r*.045,hue,light);
            if(kind>=0) {
                double ray=wave+(i%6==0?.45:i%2==0?.22:.02);
                g.beam(c.add(v),c.add(v.scale(ray)),r*.037,hue,.87*light);
                if(i%6==0) g.star(c.add(v.scale(ray)),r*.09,hue,light*.82);
            } else {
                g.beam(c.add(prev.scale(.88)),c.add(v.scale(.88)),r*.14,hue,light);
            }
            prev=v;
        }
    }
}
