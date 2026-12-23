package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;
import static dev.twf.finalboss.boss.PatternGeometry.radial;
import static dev.twf.finalboss.boss.PatternGeometry.CLOCK_SEED;
import static dev.twf.finalboss.boss.PatternGeometry.CLOCK_START;

/** Two opposed, driven cutting edges. All points are relative to the camera. */
final class ClockBlade {
    private static final int WHITE=0xe4ffff, ICE=0x62efff, BLUE=0x387aff, VIOLET=0xb180ff,
            GOLD=0xffc552, AMBER=0xff792f, INK=0x171231, STEEL=0x4d4b9a, BRONZE=0xa34e24;
    private static final Vec3 UP=new Vec3(0,1,0);

    private final KnightClient.Mesh mesh;
    private final Radiance g;
    private final Vec3 hub;
    private final double t,alpha,angle,heat,grow;
    private final int radius;
    private ClockBlade(KnightClient.Mesh mesh,Radiance g,Vec3 hub,int radius,double t,double opacity) {
        this.mesh=mesh;
        this.g=g;
        this.hub=hub;
        this.radius=radius;
        this.t=t;
        angle=theta(t);
        grow=ease((t-CLOCK_SEED+1)/(CLOCK_START-CLOCK_SEED));
        heat=.55+.45*grow;
        alpha=opacity*ease((t-CLOCK_SEED+1)/2);
    }
    static void draw(KnightClient.Mesh m,Radiance g,Vec3 hub,int radius,double t,double opacity) {
        if(radius<1 || t<CLOCK_SEED || opacity<=0) return;
        var blade=new ClockBlade(m,g,hub,radius,t,opacity);
        blade.pivot();
        blade.hand(1);
        blade.hand(-1);
    }

    // The chain is attached to the actual animated lance socket, not to its last server position.
    static void feed(Radiance g,Vec3 tip,Vec3 center,double t) {
        if(t<CLOCK_SEED) return;
        Vec3 socket=center.add(0,1.46,0);
        Vec3 dir=socket.subtract(tip).normalize(), side=dir.cross(UP);
        side=side.lengthSqr()<.0001?new Vec3(1,0,0):side.normalize();
        Vec3 up=dir.cross(side);
        double strength=ease((t-CLOCK_SEED+1)/3);
        g.beam(tip,socket,.135,ICE,strength*.76);
        g.beam(tip,socket,.74,BLUE,strength*.25);
        // Twisted links and a bright pulse travelling from hand to pinion.
        Vec3 last=tip;
        for(int i=1;i<=38;i++) {
            double u=i/38.,v=sin(PI*u)*.175, a=PI*10*u-t*.19;
            Vec3 p=tip.lerp(socket,u).add(side.scale(cos(a)*v)).add(up.scale(sin(a)*v));
            double pulse=fract(u-t*.056);
            double power=strength*(.64+.32*cos(a));
            g.beam(last,p,.11,GOLD,power);
            if(pulse<.095) g.disc(p,.43,ICE,strength*(1-pulse/.095));
            last=p;
        }
    }

    private static double fract(double x) { return x-floor(x); }
    private static double ease(double x) { x=min(1,max(0,x)); return x*x*(3-2*x); }
    private double theta(double age) { return PatternGeometry.clockAngle(radius,age); }
    private double length(double a) { return (radius+.5)/max(cos(a),sin(a)); }
    private int ink(int color,double opacity) { return color|((int)(255*opacity*alpha)<<24); }

    // A toothed, two-block hub marks the central damage disk and anchors the power cable.
    private void pivot() {
        Vec3 core=hub.add(0,.77,0),cap=hub.add(0,1.38,0);
        g.pool(hub,2.28,VIOLET,.62*alpha);
        g.ring(hub,2,.21,GOLD,.94*alpha);
        mesh.ring(hub,1.98,.086,ink(GOLD,.88));
        for(int j=0;j<16;j++) {
            double a=j*PI/8+angle;
            Vec3 d=radial(a,1),n=radial(a+PI/8,1);
            Vec3 rim=core.add(d.scale(1.12)),next=core.add(n.scale(1.12));
            Vec3 lo=hub.add(d.scale(.69)),hi=hub.add(n.scale(.69));
            mesh.quad(lo,hi,next,rim,ink((j&1)==0?STEEL:INK,.94));
            mesh.quad(rim,next,cap.add(n.scale(.52)),cap.add(d.scale(.52)),ink((j&1)==0?INK:STEEL,.97));
            mesh.beam(rim,next,.083,ink(GOLD,1));
            if((j&1)==0) {
                Vec3 tip=hub.add(d.scale(1.83)).add(0,.24,0);
                mesh.quad(lo,rim,tip,tip,ink(GOLD,.96));
                mesh.quad(rim,next,tip,tip,ink(BRONZE,.95));
                g.beam(rim,tip,.13,GOLD,.66*alpha);
                g.disc(tip,.34,AMBER,.73*alpha);
            }
        }
        mesh.ring(cap,.51,.096,ink(GOLD,1));
        g.ring(cap,.48,.22,ICE,.93*alpha);
        g.star(cap,.67,ICE,.96*alpha);
        double pulse=t-CLOCK_START+3;
        if(pulse>0 && pulse<10) g.ring(hub,.21*pulse,.29,WHITE,(10-pulse)*.12*alpha);
    }

    private void hand(int sign) {
        Vec3 dir=radial(angle,sign),front=dir.cross(UP);
        double reach=length(angle)*grow;
        if(reach<.9) return;
        int accent=sign>0?GOLD:VIOLET;
        Vec3 a=hub.add(dir.scale(.7)),b=hub.add(dir.scale(reach));
        // This line touches the floor to show that a jump does not avoid the blade.
        g.beam(a,b,.57,BLUE,heat*.55*alpha);
        g.beam(a,b,.10,ICE,heat*.78*alpha);
        g.beam(a.add(0,.77,0),b.add(0,.77,0),.66,BLUE,.29*heat*alpha);
        wake(sign,accent);
        // Number of articulated sections is stable as the tip rounds a square corner.
        int count=max(3,(int)ceil(radius/2.45));
        double pitch=(length(angle)-.72)/count;
        for(int i=0;i<count;i++) {
            double x=.72+i*pitch;
            if(reach<=x+.05) break;
            double width=min(reach-x,pitch);
            Vec3 root=hub.add(dir.scale(x));
            panel(root,dir.scale(width),front,accent,i==count-1);
            crest(root,dir.scale(width),front,i,sign,i==count-1);
            if(t>=CLOCK_START-1) sparks(i,sign,(i+.78)/count);
        }
        g.star(b.add(0,.67,0),.82,accent,.95*alpha);
        g.pool(b,1.1,ICE,.83*alpha);
        if(t>=CLOCK_START-1) sparks(count,sign,1);
    }

    // Tall, swept-back axe heads break up the silhouette even from the far parapet.
    // Only height changes. The edge still cuts the same one-block-wide strip.
    private void crest(Vec3 root,Vec3 run,Vec3 front,int i,int sign,boolean last) {
        double h=(last?3.55:i%2==0?2.64:2.04)*ease((t-10)/16);
        Vec3 base=root.add(0,1.06,0);
        if(h<1.15) return;
        Vec3 tip=root.add(run.scale(.97)).add(0,h,0);
        Vec3 spine=root.add(run.scale(.54)).add(0,h*.67,0);
        Vec3 heel=base.add(run.scale(.06)), socket=base.add(run.scale(.75));
        Vec3 neck=base.add(run.scale(.86)).add(0,h*.44-.38,0);
        Vec3 keel=tip.subtract(run.scale(.11)).add(0,-.49,0);
        for(int face=-1;face<=1;face+=2) {
            Vec3 normal=front.scale(face);
            Vec3 low=heel.add(normal.scale(.35)),right=socket.add(normal.scale(.33));
            Vec3 ridge=spine.add(normal.scale(.23)),cut=neck.add(normal.scale(.13));
            Vec3 apex=keel.add(normal.scale(.085));
            mesh.quad(low,right,cut,ridge,ink(INK,1));
            mesh.quad(ridge,cut,tip,apex,ink(0x392779,1));
            mesh.quad(low,ridge,spine,heel,ink(STEEL,1));
            mesh.quad(ridge,apex,tip,spine,ink(0x8275d8,1));
            mesh.quad(right,cut,neck,socket,ink(BRONZE,1));
            mesh.quad(cut,tip,tip,neck,ink(GOLD,1));
            mesh.quad(low,low.add(run.scale(.12)),ridge,spine,ink(GOLD,.97));
            mesh.beam(ridge,tip,.09,ink(GOLD,1));
            mesh.beam(low,ridge,.091,ink(GOLD,1));
            mesh.beam(cut,tip,.075,ink(ICE,1));
            Vec3 gem=low.lerp(right,.59).lerp(ridge,.45).add(normal.scale(.09));
            Vec3 slash=run.scale(.13).add(0,h*.13,0);
            mesh.quad(gem.subtract(slash),gem.add(run.scale(.09)),gem.add(slash),gem.subtract(run.scale(.09)),ink(ICE,1));
            g.disc(gem,.30,BLUE,.81*alpha);
        }
        g.beam(spine,tip,.13,GOLD,.72*alpha);
        if(t>=CLOCK_START-1) {
            double f=.78+.22*sin(i*2.4+t*.45+sign);
            Vec3 streak=tip.subtract(front.scale(f*2.05)).add(0,.55*f,0);
            Vec3 up=UP.scale(.35*f);
            g.stroke(tip,streak,up,up.scale(.1),ICE,VIOLET,.81*alpha,.05*alpha);
            g.disc(tip,.35,GOLD,.81*alpha);
        }
    }

    // A wedge of gunmetal around a luminous split. Opposite sides share the same silhouette,
    // so a player sees the cutting edge from the far side as well as from the incoming side.
    private void panel(Vec3 root,Vec3 run,Vec3 front,int accent,boolean end) {
        Vec3 a=root.add(0,.76,0),b=a.add(run);
        double h=end?.63:.51;
        Vec3 crown=a.add(run.scale(.25)).add(0,h,0),nose=b.add(0,end?.57:.13,0);
        Vec3 top=a.add(0,.26,0),heel=a.add(run.scale(.63)).add(0,-.68,0);
        Vec3 next=b.add(0,end?-.48:-.2,0);
        Vec3 tooth=a.add(run.scale(.79)).add(front.scale(.23)).add(0,-.72,0);
        for(int face=-1;face<=1;face+=2) {
            Vec3 side=front.scale(face);
            Vec3 l=a.add(side.scale(.32)),r=b.add(side.scale(end?.05:.32));
            Vec3 crest=crown.add(side.scale(.15));
            // Upper gold-trimmed ridge, a dark chased middle plate and an icy knife edge.
            mesh.quad(l,top,crown,crest,ink(BRONZE,.95));
            mesh.quad(l,crest,nose,r,ink(INK,.98));
            mesh.quad(crest,crown,nose,nose,ink(STEEL,1));
            mesh.quad(l,r,next,heel,ink(STEEL,.96));
            mesh.quad(heel,next,tooth,tooth,ink(ICE,.92));
            mesh.quad(l,heel,tooth,tooth,ink(BLUE,.85));
            Vec3 guard=l.add(run.scale(.17)).add(0,.10,0);
            mesh.quad(l.add(0,-.18,0),l.add(0,.18,0),guard,guard.add(0,-.26,0),ink(accent,.97));
            mesh.beam(crest,nose,.062,ink(accent,.98));
            mesh.beam(l,r,.081,ink(ICE,.92));
            g.beam(l,r,.22,ICE,.55*alpha*heat);
            g.beam(r,tooth,.14,ICE,.62*alpha*heat);
            g.disc(guard,.24,accent,.85*alpha);
        }
        // Leading serration reaches the same half-block extent as the server's swept line.
        Vec3 lip=a.add(front.scale(.485)).add(run.scale(.73)).add(0,-.21,0);
        Vec3 edge=a.add(front.scale(.32));
        mesh.quad(edge,lip,tooth,tooth,ink(ICE,.94));
        mesh.beam(lip,tooth,.086,ink(WHITE,1));
        g.beam(lip,tooth,.21,WHITE,.86*alpha);
        g.pool(tooth,.62,AMBER,.92*alpha*heat);
    }

    // Reconstruct earlier angles and their own clipped lengths. Low-alpha ribbons stay behind
    // the active edge; the thin violet wisps do not mark any additional damage area.
    private void wake(int sign,int accent) {
        if(t<CLOCK_START) return;
        Vec3 a=hub.add(0,.63,0);
        Vec3 prev=radial(angle,sign*length(angle));
        for(int i=1;i<=9;i++) {
            double age=max(CLOCK_START-1,t-i*2.1),beta=theta(age);
            Vec3 cur=radial(beta,sign*length(beta));
            double f=1-i/10.;
            mesh.quad(a.add(prev.scale(.15)),a.add(prev),a.add(cur),a.add(cur.scale(.15)),
                    ink(i<3?BLUE:VIOLET,.34*f*f));
            for(int j=1;j<=5;j++) {
                double distance=j*.2;
                Vec3 p=a.add(prev.scale(distance)),q=a.add(cur.scale(distance));
                Vec3 drop=UP.scale(.34*f);
                g.stroke(p,q,drop,drop.scale(.83),i==1?WHITE:accent,accent,.72*f*f*alpha,.61*f*f*alpha);
            }
            prev=cur;
            if(age<=CLOCK_START-1) break;
        }
    }

    // Sparks shed by each lower tooth keep their own launch position as the weapon sweeps on.
    private void sparks(int index,int sign,double fraction) {
        for(int i=0;i<6;i++) {
            double seed=index*7.31+i*2.23+sign*1.3;
            double dt=fract((t+seed)/6.7)*6.7;
            if(t-dt<CLOCK_START-1) continue;
            double at=theta(t-dt);
            Vec3 along=radial(at,sign),back=UP.cross(along);
            Vec3 source=hub.add(along.scale(.72+(length(at)-.72)*fraction)).add(0,.045,0);
            double speed=.31+.15*sin(seed);
            Vec3 eject=back.scale(.27+.23*cos(seed*.74)).add(along.scale(.16*sin(seed*.9)));
            Vec3 p=source.add(eject.scale(dt)).add(0,dt*(speed-.036*dt),0);
            if(p.y<source.y || p.lengthSqr()<.24) continue;
            Vec3 v=eject.add(0,speed-.072*dt,0);
            double fade=(1-dt/7)*alpha;
            g.beam(p,p.subtract(v.scale(1.39)),.098,i==1?WHITE:GOLD,fade*.98);
            g.disc(p,.27,i==1?ICE:AMBER,fade*.8);
        }
    }
}
