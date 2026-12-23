package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static dev.twf.finalboss.boss.LastThread.*;

/** The cutting edge follows the same polyline as the server. Coordinates
 * are relative to the eye, including the previous positions of each strand. */
final class LastThreadArt {
    private record Dye(int steel,int hot,int cool,int glint) {}
    private static final Dye MOON=new Dye(0x201144,0xf073ff,0x6436ff,0xffdcff);
    private static final Dye SUN=new Dye(0x3b163f,0xffbc34,0xae45ff,0xfff1ad);
    private static final Dye ARC=new Dye(0x101f58,0x57cdff,0x853dff,0xdffcff);
    private static final Dye BELL=new Dye(0x321234,0xff7044,0xff288b,0xffffc2);
    private static final Dye ECLIPSE=new Dye(0x360e24,0xff4425,0xff9b15,0xffed8c);
    private static final Dye FROST=new Dye(0x082d48,0x5bfffc,0x267cff,0xd7ffff);
    private LastThreadArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 a,Vec3 b,int key,double age,double opacity) {
        if(opacity<=0) return;
        int type=kind(key);
        Dye dye=switch(type) {
            case SCISSORS -> MOON;
            case NOOSE -> SUN;
            case BRANCH -> ARC;
            case CLOCK -> BELL;
            case VERDICT -> ECLIPSE;
            default -> FROST;
        };
        Vec3[][] history=new Vec3[4][];
        double t=max(0,age);
        visit(a,b,key,max(0,t-(type==WAKE?2.2:1.35)),(i,line,r,live)->history[i]=line);
        sample(a,b,key,t,(i,line,r,live)->{
            if(line.length<2) return;
            double fade=opacity;
            if(type==NOOSE) {
                // A collapsing loop briefly maps every edge to its central knot.
                // Join the highlights into one flare before they can stack up.
                double open=unit(line[0].distanceTo(line[line.length/2])*.26);
                fade*=open;
                if(live && open<1) g.star(a,.77,dye.hot,opacity*(1-open)*.81);
                if(open<.03) return;
            }
            ribbon(m,g,line,history[i],i,type,dye,t,r,live,fade);
        });
    }

    private static double unit(double x) { return max(0,min(1,x)); }
    private static int paint(int rgb,double alpha) { return rgb|((int)(255*unit(alpha))<<24); }
    private static double phase(double t) { return t-floor(t); }

    /** The bevel is behind the emissive edge so it darkens a busy sky without
     * cutting through the glow in the depth buffer. Use a shared cross section
     * at bends and a pointed tip at each open end. */
    private record Edge(Vec3 p,Vec3 wing,Vec3 tip,Vec3 after,double alpha,double current) {}

    private static void ribbon(KnightClient.Mesh m,Radiance g,Vec3[] line,Vec3[] old,int id,
                               int type,Dye dye,double t,double radius,boolean live,double opacity) {
        int n=line.length-1;
        boolean loop=line[0].distanceToSqr(line[n])<1e-5;
        double width=max(.19,radius-.29)*(live?1:.32);
        double twist=t*(live?.51:-.26)+id*2.49;
        double center=phase(t*(live?.058:.038)+id*.38197);
        if((id&1)!=0) center=1-center;
        Vec3 side=null;
        Edge first=null,prev=null;
        for(int j=0;j<=n;j++) {
            double u=j/(double)n;
            Vec3 p=line[j];
            Vec3 d=line[j==n?(loop?1:n):j+1].subtract(line[j==0?(loop?n-1:0):j-1]);
            Vec3 normal=d.cross(p);
            if(normal.lengthSqr()<1e-8) normal=side==null?g.left:side;
            else normal=normal.normalize();
            if(side!=null && normal.dot(side)<0) normal=normal.reverse();
            side=normal;
            double range=p.length();
            double fade=opacity*unit((range-.47)*.63)*unit((175-range)/55);
            double taper=loop?1:.09+.91*unit(min(u,1-u)*6);
            // Light runs toward the midpoint during windup, then races along the blade.
            double dist=live?abs(u-center):abs(abs(2*u-1)-(1-center));
            if(loop && live) dist=min(dist,1-dist);
            double pulse=unit(1-dist*5.3);
            double w=min(range*.062,width*taper*(.86+.29*pulse));
            double warp=switch(type) {
                case SCISSORS -> 1.32-.76*u;
                case CLOCK -> .72+.58*u;
                case BRANCH -> .35+.25*sin(j*2.6+twist);
                case VERDICT -> .74+.54*sin(u*PI*4-twist);
                default -> .52+.4*cos(u*PI*4-twist);
            };
            Vec3 wing=side.scale(w);
            Vec3 trail=old[j].subtract(p);
            double len=trail.length();
            if(len>0) trail=trail.scale(min(.5,min(2.6,range*.11)/len));
            Edge e=loop && j==n?first:new Edge(p,wing,p.add(wing.scale(warp)),trail,fade,pulse);
            if(j==0) first=e;
            if(prev!=null) segment(m,g,prev,e,dye,live,type);
            prev=e;
        }
        // Slender, non-periodic streamers peel off the travelling flare. They
        // never extend the contact shape with a second bright, false edge.
        if(live) sparks(g,line,center,(id&1)==0?1:-1,twist,dye,opacity);
    }

    private static Edge clip(Edge behind,Edge ahead,double u) {
        // Taper geometry entering the near plane. The two ends of a long
        // blade can both be distant while its midpoint passes through the eye.
        Vec3 p=behind.p.lerp(ahead.p,u);
        double fade=unit((p.length()-.45)*.6);
        return new Edge(p,behind.wing.lerp(ahead.wing,u).scale(fade),
                p.lerp(behind.tip.lerp(ahead.tip,u),fade),
                behind.after.lerp(ahead.after,u).scale(fade),ahead.alpha*fade,ahead.current);
    }
    private static void segment(KnightClient.Mesh m,Radiance g,Edge a,Edge b,Dye dye,boolean live,int type) {
        if(max(a.alpha,b.alpha)<.01) return;
        double da=a.p.dot(g.look)-.42, db=b.p.dot(g.look)-.42;
        if(da<=0 && db<=0) return;
        if(da<0) a=clip(a,b,da/(da-db));
        if(db<0) b=clip(b,a,db/(db-da));
        double alpha=(a.alpha+b.alpha)*.5;
        Vec3 p=a.p.scale(1.001), q=b.p.scale(1.001);
        if(live) {
            // A solid back, a narrower contrasting bevel and a thin hot edge.
            m.quad(p.subtract(a.wing.scale(.58)),q.subtract(b.wing.scale(.58)),
                    b.tip.scale(1.001),a.tip.scale(1.001),paint(dye.steel,.87*alpha));
            double f=type==WAKE?.19:.115;
            g.stroke(a.p.add(a.after),b.p.add(b.after),a.after,b.after,
                    dye.cool,dye.cool,a.alpha*f,b.alpha*f);
            g.stroke(a.tip,b.tip,a.wing.scale(.33),b.wing.scale(.33),
                    dye.hot,dye.hot,a.alpha*.68,b.alpha*.68);
        }
        double aLight=a.alpha*(live?.68+.22*a.current:.27+.36*a.current);
        double bLight=b.alpha*(live?.68+.22*b.current:.27+.36*b.current);
        double halo=1.85*g.spread;
        if(halo>0 && g.intensity>0)
            g.stroke(a.p,b.p,a.wing.scale(halo),b.wing.scale(halo),dye.cool,dye.cool,
                    aLight*.53*g.intensity,bLight*.53*g.intensity);
        g.stroke(a.p,b.p,a.wing,b.wing,dye.hot,dye.hot,aLight,bLight);
        g.stroke(a.p,b.p,a.wing.scale(.29),b.wing.scale(.29),dye.glint,dye.glint,
                aLight*(.55+.43*a.current),bLight*(.55+.43*b.current));
    }

    private static Vec3 at(Vec3[] line,double u) {
        double x=unit(u)*(line.length-1);
        int i=min((int)x,line.length-2);
        return line[i].lerp(line[i+1],x-i);
    }

    private static void sparks(Radiance g,Vec3[] line,double u,int sign,double t,Dye dye,double opacity) {
        Vec3 head=at(line,u);
        double power=opacity*unit((head.length()-1.1)/3)*unit(min(u,1-u)*10);
        if(power<.03 || head.dot(g.look)<.25) return;
        Vec3 d=head.subtract(at(line,u-.066*sign)).cross(head);
        Vec3 side=d.lengthSqr()<1e-6?g.up:d.normalize();
        g.disc(head,.82,dye.glint,power*.69);
        for(int i=-1;i<=1;i+=2) {
            Vec3 prev=head;
            for(int j=1;j<=5;j++) {
                double v=j*.2;
                Vec3 p=at(line,u-sign*v*(.09+i*.025))
                        .add(side.scale(i*v*(.6+.33*sin(t*1.1+v*3+i))));
                g.beam(prev,p,.16-.11*v,j==1?dye.glint:dye.hot,power*(1-.84*v));
                prev=p;
            }
        }
    }
}
