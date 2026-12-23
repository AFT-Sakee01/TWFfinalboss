package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.DyingStar.*;
import static java.lang.Math.*;

/** A single clock survives the removal of the rider. All geometry is
 * camera-relative. The small embers and debris are cosmetic and local. */
final class DyingStarArt {
    private static final int WHITE=0xfff5d5, ICE=0x55dcff, BLUE=0x295aff, PURPLE=0xad5aff,
            GOLD=0xffbd44, AMBER=0xff651e;
    private static final int[] FACE={ICE,PURPLE,GOLD,0xe8bbff};
    private static final int[] EDGE={BLUE,0x5834dd,AMBER,0x8135ee};
    private static final double TURN=PI*2, GOLDEN=2.399963229728653;
    private static final Vec3 UP=new Vec3(0,1,0);
    private DyingStarArt() {}
    private static double unit(double a) { return min(1,max(0,a)); }
    private static double ease(double a) { a=unit(a); return a*a*(3-2*a); }
    private static int paint(int rgb,double opacity) { return rgb|((int)(255*unit(opacity))<<24); }
    private static Vec3 polar(double a,double r,double y) { return new Vec3(r*cos(a),y,r*sin(a)); }
    private static boolean visible(Radiance g,Vec3 p,double extra) {
        double z=p.dot(g.look);
        return z>.45 && abs(p.dot(g.left))<3*z+extra && abs(p.dot(g.up))<1.5*z+extra;
    }

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 feet,float t,Vec3[] leading) {
        if(t<0 || t>=END) return;
        Vec3 core=center(feet,t);
        int budget=KnightVisuals.SPARKS.get();
        if(t<BURST) {
            recall(m,g,core,t);
            return;
        }
        double age=t-BURST;
        double flare=exp(-.143*age);
        g.star(core,11*flare+1,GOLD,.98*flare);
        g.disc(core,19+age*.34,PURPLE,flare);
        g.pool(feet.add(0,.22,0),17,AMBER,flare);
        if(age<24) {
            // A short, horizontal split at the instant the armour opens.
            double r=min(44,core.length()*.85)*ease((age+1)/4);
            Vec3 wing=g.left.scale(r);
            for(int side=-1;side<=1;side+=2)
                streak(g,core,core.add(wing.scale(side)),.94,.02,WHITE,ICE,flare,0);
        }
        shock(g,feet,age);
        for(int i=0;i<LANCES;i++) {
            Vec3 v=leading!=null && i<LEADING && i<leading.length && leading[i]!=null?
                    leading[i]:velocity(i);
            lance(m,g,core,age,v,i);
        }
        // Cosmetic fragments share the user's particle budget. The main
        // spears and the shock front remain readable with sparks disabled.
        for(int i=0;i<min(280,budget*3/5);i++) scatter(g,core,age,i);
        for(int i=0;i<min(92,budget/4);i++) debris(m,g,feet,age,i);
        for(int i=0;i<min(68,budget*3/20);i++) ash(g,feet,age,i);
    }

    // A pilot can fly through a wake. Clip it at the near plane and taper
    // its apparent width at both ends before emitting additive geometry.
    private static void streak(Radiance g,Vec3 a,Vec3 b,double wa,double wb,
                               int ca,int cb,double la,double lb) {
        double x=a.dot(g.look),y=b.dot(g.look);
        if(max(x,y)<.4 || max(la,lb)<.005) return;
        if(x<.4) { a=a.lerp(b,(.4-x)/(y-x)); la=wa=0; }
        else if(y<.4) { b=b.lerp(a,(.4-y)/(x-y)); lb=wb=0; }
        Vec3 n=a.cross(b);
        if(n.lengthSqr()<1.e-8) return;
        n=n.normalize();
        double da=a.length(),db=b.length();
        g.stroke(a,b,n.scale(min(wa,da*.059)),n.scale(min(wb,db*.059)),ca,cb,
                la*unit((da-.45)/3),lb*unit((db-.45)/3));
    }

    private static Vec3 falling(Vec3 core,int i,double u) {
        double r=(21+17*(1+sin(13.81*i)))*u;
        return core.add(polar(i*GOLDEN+(i%2==0?1:-1)*1.2*u,r,
                (17+14*cos(i*8.31))*u+4*sin(u*PI)));
    }
    private static void recall(KnightClient.Mesh m,Radiance g,Vec3 core,double t) {
        double a=t/BURST;
        for(int i=0;i<64;i++) {
            double u=1-(t-i%5)/(BURST-1-i%5-i%4);
            if(u<=0 || u>1) continue;
            Vec3 p=falling(core,i,u),tail=falling(core,i,u+.115);
            double opacity=ease((1-u)*6)*ease(u*8);
            if(visible(g,p,6)) {
                double near=unit((p.distanceTo(core)-1)/4.5);
                LastSalvoArt.dart(m,g,tail,p,i%3,opacity*(.08+.63*near));
            }
        }
        // The broken star shell spins down into the breastplate.
        for(int i=0;i<3;i++) {
            double r=.47+(14+i*3.8)*(1-a)*(1-a);
            double az=i*2.1+t*.11;
            Vec3 x=polar(az,1,0), y=polar(az+PI/2,.6,.8);
            Vec3 last=null;
            for(int j=0;j<=28;j++) {
                double angle=j*.172+t*.26;
                Vec3 p=core.add(x.scale(cos(angle)*r)).add(y.scale(r*sin(angle)));
                if(j>0) streak(g,last,p,.065+r*.018,.076+r*.018,EDGE[i],FACE[i],.11,.34);
                last=p;
            }
            g.star(last,.9,FACE[i],.62);
        }
        g.disc(core,1+2*a,PURPLE,.24+a*.29);
        g.star(core,.4+1.7*a*a,WHITE,.24+.51*a);
    }

    private static void lance(KnightClient.Mesh m,Radiance g,Vec3 core,double t,Vec3 v,int i) {
        boolean main=i<LEADING;
        double a=ease((END-BURST-t)/(main?22:30))*ease(t/1.7);
        if(a<=.003 || v.lengthSqr()<.01) return;
        Vec3 tip=core.add(v.scale(t));
        Vec3 dir=v.normalize();
        int k=i&3;
        // The long trails start together at the rider and tear free once
        // the front has crossed the tower, leaving space for falling metal.
        double span=min(v.length()*t,main?78:37);
        Vec3 tail=tip.subtract(dir.scale(span));
        double w=(main?1.47:.65)*(.65+.35*ease(t/5));
        double power=a*(main?1:.6);
        streak(g,tip,tail,w*1.6,w*.03,FACE[k],EDGE[k],.72*power,0);
        streak(g,tip,tail,w*.32,0,WHITE,FACE[k],.95*power,0);
        if(!visible(g,tip,16)) return;
        double depth=tip.dot(g.look);
        double size=min(w*(main?1.19:1),min(depth*.12,span*.14));
        a*=unit((depth-.5)/4);
        if(size<.03 || a<.01) return;
        Vec3 x=Starfall.tangent(dir),y=dir.cross(x);
        Vec3 center=tip.subtract(dir.scale(3.18*size)), end=tip.subtract(dir.scale(5.42*size));
        double roll=.154*t+i;
        for(int j=0;j<4;j++) {
            double u=roll+j*PI/2;
            Vec3 rim=x.scale(cos(u)*size).add(y.scale(sin(u)*size));
            Vec3 side=center.add(rim), next=center.add(dir.cross(rim));
            m.quad(tip,side,end,next,paint((j&1)==0?FACE[k]:EDGE[k],a*.96));
            if(main || j%2==0) {
                g.beam(tip,side,.34*size,WHITE,a);
                Vec3 barb=end.add(rim.scale(1.44));
                m.quad(side,barb,end,end,paint(FACE[k],a*.79));
                streak(g,barb,tail,size*.24,0,FACE[k],EDGE[k],.67*a,0);
            }
        }
        g.star(tip,size*2.15,FACE[k],power);
    }

    private static void shock(Radiance g,Vec3 feet,double t) {
        double a=unit(t)*ease(1-t/57);
        if(a<.005) return;
        // A thin edge and a broad, torn pressure skirt move together.
        double radius=6.31*t/(1+.009*t);
        Vec3 last=null,inside=null;
        for(int i=0;i<=128;i++) {
            double angle=i*TURN/128;
            double crest=.55+.27*sin(angle*13+t*.23)+.18*cos(angle*31);
            Vec3 p=feet.add(polar(angle,radius,.3+.24*crest));
            Vec3 q=feet.add(polar(angle,radius*(.96-.078*crest),.4+crest*min(radius*.14,4)));
            if(i>0) {
                streak(g,last,p,.27+radius*.009,.27+radius*.009,WHITE,ICE,.83*a,.83*a);
                streak(g,inside,q,1.35,1.35,PURPLE,BLUE,crest*a,.48*crest*a);
                if(last.dot(g.look)>2 && p.dot(g.look)>2) {
                    g.stroke(last,p,inside.subtract(last),q.subtract(p),ICE,ICE,.33*crest*a,.27*crest*a);
                }
            }
            last=p;
            inside=q;
        }
        // The sky shock has two incomplete lobes at different inclinations.
        for(int j=0;j<2;j++) {
            double az=.74+j*1.77;
            Vec3 x=polar(az,radius*.84,0);
            Vec3 y=polar(az+PI/2,radius*(j==0?.41:-.32),radius*(j==0?.57:.76));
            last=null;
            for(int i=0;i<=84;i++) {
                double u=PI*i/84.;
                Vec3 p=feet.add(x.scale(cos(u))).add(y.scale(sin(u)));
                double power=a*(.5+.45*cos(u*8-t*.21));
                if(i>0) streak(g,last,p,.6,.6,j==0?GOLD:PURPLE,WHITE,power,power);
                last=p;
            }
        }
    }

    private static void scatter(Radiance g,Vec3 core,double t,int i) {
        double y=.27+.72*sin(i*5.462);
        Vec3 v=polar(GOLDEN*i+.11*sin(i*16.94),sqrt(1-y*y),y);
        double speed=2.9+1.8*cos(i*35.5);
        // Drag pulls thin filaments behind the leading spears.
        double distance=speed*t/(1+t*.014);
        Vec3 p=core.add(v.scale(distance));
        if(!visible(g,p,9)) return;
        double a=unit(t/2)*ease((37+14*cos(i*8.04)-t)/16);
        if(a<.004) return;
        int k=i%3;
        Vec3 tail=p.subtract(v.scale(min(distance,1.72*speed+.054*distance)));
        double width=(.124+.09*sin(i*.195))*(1+distance*.011);
        streak(g,p,tail,width,0,FACE[k],EDGE[k],a*.85,0);
        if(i%4==0) g.star(p,.49+distance*.008,FACE[k],a*.74);
    }

    // A fragment comes from a splintering plate or the floor when the
    // pressure front reaches it. Follow free fall and one damped rebound.
    private static void debris(KnightClient.Mesh m,Radiance g,Vec3 feet,double t,int i) {
        boolean metal=i%3==0;
        double angle=i*GOLDEN, r=metal?0:2.1+8.7*abs(sin(i*.715));
        t-=r/6.2;
        if(t<0) return;
        double v=(metal?.87:.49)+.42*cos(i*4.91);
        double h=metal?2.1:.09;
        double impact=(v+sqrt(v*v+.16*h))/.08;
        double bounce=.31*(impact*.08-v);
        double dt=max(0,t-impact),air=min(impact,t);
        double y=.09+max(0,h+v*air-.04*air*air)+max(0,bounce*dt-.04*dt*dt);
        double speed=.42+.36*sin(i*1.97);
        double dist=r+speed*(air+.24*min(dt,25*bounce));
        Vec3 p=feet.add(polar(angle,dist,y));
        if(!visible(g,p,2)) return;
        double a=ease((11+25*bounce-dt)/11)*unit((p.length()-1)/3);
        if(a<.005) return;
        int k=i%4;
        double radius=metal?.3+.15*sin(i*1.38):.14;
        Vec3 side=polar(angle+PI/2,radius,0);
        double spin=air*.44+i+min(dt,bounce*25)*.15;
        Vec3 front=polar(angle,radius*cos(spin),radius*sin(spin));
        Vec3 tip=p.add(front.scale(1.86)),heel=p.subtract(front),ridge=p.add(front.cross(side).normalize().scale(radius*.54));
        m.quad(tip,p.add(side),heel,ridge,paint(metal?0x625695:0x835fc1,a));
        m.quad(tip,ridge,heel,p.subtract(side),paint(metal?0x261944:0x422685,a));
        g.beam(tip,p.add(side),.10,FACE[k],a*.89);
        if(t<impact) {
            Vec3 tail=p.subtract(polar(angle,speed*2.1,2.1*(v-.08*t)));
            streak(g,p,tail,radius*.72,0,FACE[k],EDGE[k],a*.73,0);
        } else if(dt<3) g.star(p,radius*4,GOLD,unit(1-dt/3)*a);
    }

    private static void ash(Radiance g,Vec3 feet,double t,int i) {
        double u=t/(END-BURST);
        double a=ease(u*6)*ease((1-u)*3.2);
        double angle=i*GOLDEN+.9*u;
        double r=(2.3+11*abs(cos(i*.41)))*ease(u*3);
        Vec3 p=feet.add(polar(angle,r,1.55+u*(11+9*sin(i*9.713))+.45*sin(i+t*.2)));
        if(!visible(g,p,2)) return;
        double light=a*(.55+.43*sin(t*.25+i*1.1));
        g.star(p,.47+.28*cos(i*3.96),FACE[i%3],light);
        streak(g,p,p.subtract(UP.scale(.74)),.065,0,WHITE,PURPLE,light,0);
    }
}
