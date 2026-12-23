package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Server samples are the spine of each seeker. Only the wake and sparks are local. */
final class MissileArt {
    private static final Vec3 X=new Vec3(1,0,0), UP=new Vec3(0,1,0);
    private static final int WHITE=0xfff6dd, RED=0xff403c;
    private static final List<Flight> flights=new ArrayList<>(12);
    private static Fx.Shape lock;
    private static long locked;
    private static int owner=-1;

    private MissileArt() {}

    private static final class Flight {
        // Newest first. Index zero is the end of the segment currently being rendered.
        final Vec3[] path=new Vec3[17];
        final int slot;
        int size,step,rgb,accent;
        boolean active,hit,terminal;
        long seen,firstDraw;

        Flight(int slot) { this.slot=slot; }

        // Successive casts reuse the wing ports. Join samples at the actual
        // segment endpoint so a new launch can't steal a distant bolt's tail.
        boolean follows(Fx.Shape s) {
            if(s.kind()==Fx.Kind.HUNTER_HIT)
                return path[0].distanceToSqr(s.b())<1e-6 && path[1].distanceToSqr(s.a())<1e-6;
            return !hit && (int)abs(s.width())==step+1 && path[0].distanceToSqr(s.a())<.001;
        }

        void sample(Fx.Shape s,long now) {
            active=true;
            int n=(int)abs(s.width());
            boolean impact=s.kind()==Fx.Kind.HUNTER_HIT;
            if(impact && size>0) {
                hit=true;
                seen=now;
                return;
            }
            if(size==0) {
                size=1;
                path[0]=s.a();
                accent=secondary(s.color()&0xffffff);
            }
            size=min(path.length,size+1);
            System.arraycopy(path,0,path,1,size-1);
            path[0]=s.b();
            seen=now;
            firstDraw=-1;
            hit=impact;
            step=n;
            terminal=s.width()<0;
            rgb=terminal?RED:s.color()&0xffffff;
            if(rgb==HunterSalvo.SPENT) accent=0x4c8acb;
        }
    }

    static void clear() {
        flights.clear();
        lock=null;
        owner=-1;
    }
    static void receive(Fx.Frame frame,long now) {
        if(frame.scene()!=null) {
            if(frame.scene().radius()==0) { clear(); return; }
            if(frame.scene().owner()!=owner) {
                clear();
                owner=frame.scene().owner();
            }
        }
        lock=null;
        for(var f:flights) f.active=false;
        for(var s:frame.shapes()) {
            if(s.kind()==Fx.Kind.HUNTER_MARK) {
                lock=s;
                locked=now;
            } else if(s.kind()==Fx.Kind.HUNTER || s.kind()==Fx.Kind.HUNTER_HIT) {
                int slot=s.color()>>>24;
                if(slot>=12) continue;
                Flight match=null;
                for(var f:flights) if(f.slot==slot && f.follows(s)) { match=f; break; }
                if(match==null) {
                    match=new Flight(slot);
                    flights.add(match);
                }
                match.sample(s,now);
            }
        }
        flights.removeIf(f->!f.active && (!f.hit || now-f.seen>=9));
    }

    static void draw(KnightClient.Mesh m,Radiance g,long ticks,float partial) {
        if(lock!=null && ticks-locked<=2) mark(g,lock,partial);
        flights.removeIf(f->ticks-f.seen>=(f.hit?9:4));
        for(var f:flights) {
            long age=ticks-f.seen;
            // Delivery can precede or follow ClientTick.END. Never rewind a
            // delayed missile when partial ticks restart before its next sample.
            if(f.firstDraw<0) f.firstDraw=ticks;
            double u=f.hit || ticks>f.firstDraw?1:partial;
            Vec3 p=f.path[1].lerp(f.path[0],u).subtract(g.eye);
            Vec3 axis=f.path[0].subtract(f.path[1]).normalize();
            if(axis.lengthSqr()<.5) axis=UP;
            double power=f.hit?max(0,1-(age+partial)*.19):min(1,(4-age)*.5);
            if(f.rgb==HunterSalvo.SPENT) power*=.53;
            if(power>0) wake(g,p,f,u,power);
            if(f.hit) burst(g,p,axis,age+partial,f.rgb,f.accent);
            else if(p.dot(g.look)>-2) lance(m,g,p,axis,f,f.slot+f.step*.21+u*.21,power);
        }
    }
    private static int secondary(int rgb) {
        return rgb==RED?0xffad45:(rgb&255)>100?0xa879ff:0x49e6ff;
    }
    private static Vec3 normal(Vec3 dir) { return dir.cross(abs(dir.y)>.96?X:UP).normalize(); }
    private static Vec3 radial(Vec3 u,Vec3 v,double angle) {
        return u.scale(cos(angle)).add(v.scale(sin(angle)));
    }
    private static int paint(int rgb,double opacity) {
        return rgb|((int)(255*max(0,min(1,opacity)))<<24);
    }
    private static double visibility(Vec3 p) { return min(1,max(0,(p.length()-.52)*.42)); }

    // Use shared edge vertices on both sides of a turn. The cyan/violet
    // streamers diverge from the white core before tapering to a point.
    private static void wake(Radiance g,Vec3 tip,Flight f,double u,double alpha) {
        Vec3 last=null,edge=null,side=null;
        double light=0;
        for(int j=0;j<f.size;j++) {
            Vec3 p=j==0?tip:f.path[j].subtract(g.eye);
            Vec3 next=j+1<f.size?f.path[j+1].subtract(g.eye):p;
            Vec3 tangent=next.subtract(last==null?p:last);
            Vec3 across=tangent.cross(p);
            across=across.lengthSqr()<1e-7?g.left:across.normalize();
            if(edge!=null && edge.dot(across)<0) across=across.reverse();
            double age=j==0?0:j-1+u, heat=max(0,1-age/(f.path.length-1));
            double fade=heat*alpha*visibility(p);
            double radius=min(.12*p.length(),(.12+.39*min(1,age/4))*heat);
            Vec3 width=across.scale(radius);
            Vec3 split=across.scale(radius*.61*sin(age*.61+f.step*.13));
            if(last!=null) {
                if(g.spread>0 && g.intensity>0)
                    g.stroke(last,p,edge.scale(g.spread*1.57),width.scale(g.spread*1.57),
                            f.rgb,f.rgb,.38*light*g.intensity,.38*fade*g.intensity);
                g.stroke(last,p,edge.scale(.52),width.scale(.52),f.rgb,f.rgb,.97*light,.97*fade);
                g.stroke(last,p,edge.scale(.14),width.scale(.14),WHITE,WHITE,.93*light,.93*fade);
                g.stroke(last.add(side),p.add(split),edge.scale(.19),width.scale(.19),
                        f.accent,f.accent,light,fade);
                g.stroke(last.subtract(side),p.subtract(split),edge.scale(.14),width.scale(.14),
                        f.accent,f.accent,.68*light,.68*fade);
                if((f.step-j)%4==0) g.star(p.add(split),.20*heat,f.accent,fade*.85);
            }
            last=p;
            edge=width;
            side=split;
            light=fade;
        }
    }

    private static void lance(KnightClient.Mesh m,Radiance g,Vec3 tip,Vec3 dir,Flight f,double roll,double power) {
        double alpha=power*visibility(tip);
        if(alpha<.015) return;
        Vec3 u=normal(dir), v=dir.cross(u);
        Vec3 neck=tip.subtract(dir.scale(.81));
        Vec3 root=tip.subtract(dir.scale(1.36));
        Vec3 tail=tip.subtract(dir.scale(2.04));
        int rgb=f.rgb, trim=f.terminal?0xff922f:f.accent;
        m.beam(tip,tail,.134,paint(WHITE,alpha));
        g.beam(tip,tail,.54,rgb,.88*alpha);
        // Faceted lance point, swept quillons and four independently lit vanes.
        for(int i=0;i<4;i++) {
            double a=roll+i*PI/2;
            Vec3 ray=radial(u,v,a), side=radial(u,v,a+PI/2);
            Vec3 shoulder=neck.add(ray.scale(.21)), ridge=neck.add(side.scale(.21));
            Vec3 barb=neck.add(ray.scale(.33)).subtract(dir.scale(.26));
            m.quad(tip,shoulder,neck.add(dir.scale(.05)),ridge,paint(i%2==0?WHITE:rgb,alpha*.92));
            g.beam(tip,barb,.145,rgb,alpha*.87);
            Vec3 wing=tail.add(ray.scale(f.terminal?.33:.61)).subtract(dir.scale(.27));
            Vec3 notch=tail.add(ray.scale(.17));
            m.quad(root,wing,notch,tail,paint(i%2==0?0x422764:0x183b61,.94*alpha));
            g.beam(root,wing,.21,trim,.95*alpha);
            g.beam(wing,notch,.13,rgb,alpha);
            g.star(wing,.15,rgb,alpha*.76);
        }
        g.star(tip,f.terminal?.78:.54,rgb,alpha);
        g.disc(neck,.84,rgb,.56*alpha);
        g.star(tail,.54,trim,.91*alpha);
        // Behind the nozzle a short plume follows the shaft until the wake catches up.
        g.beam(tail,tail.subtract(dir.scale(.87)),.39,trim,.76*alpha);
        if(f.terminal) circle(g,root,u,v,.5,.13,rgb,alpha*.82,16);
    }

    private static void circle(Radiance g,Vec3 c,Vec3 u,Vec3 v,double r,double w,int rgb,double alpha,int count) {
        Vec3 last=c.add(u.scale(r));
        for(int i=1;i<=count;i++) {
            Vec3 next=c.add(radial(u,v,2*PI*i/count).scale(r));
            g.beam(last,next,w,rgb,alpha);
            last=next;
        }
    }
    private static void mark(Radiance g,Fx.Shape s,float partial) {
        Vec3 mount=s.a().subtract(g.eye), target=s.b().subtract(g.eye);
        if(mount.distanceToSqr(target)<1e-6) return;
        Vec3 axis=target.subtract(mount).normalize(), u=normal(axis), v=axis.cross(u);
        int rgb=s.color()&0xffffff, trim=secondary(rgb);
        double left=max(0,s.width()-partial), charge=1-min(1,left/20);
        double radius=1.23+charge*.89, spin=charge*2.75;
        double alpha=visibility(mount);
        circle(g,mount,u,v,radius,.16,rgb,.90*alpha,40);
        circle(g,mount,u,v,radius*.81,.084,trim,.86*alpha,32);
        for(int j=0;j<8;j++) {
            double angle=PI*j/4+spin;
            Vec3 d=radial(u,v,angle);
            Vec3 tip=mount.add(d.scale(radius+(j%2==0?.62:.25)));
            Vec3 a=mount.add(radial(u,v,angle-.14).scale(radius));
            Vec3 b=mount.add(radial(u,v,angle+.14).scale(radius));
            g.beam(a,tip,.128,rgb,alpha);
            g.beam(b,tip,.128,rgb,alpha);
            g.star(tip,j%2==0?.47:.24,trim,alpha);
        }
        g.star(mount,.68+charge*.61,rgb,alpha);
        // In first person the target is the local torso. Never draw a reticle around the eye.
        if(target.lengthSqr()>9) {
            double r=1.12+left*.079;
            circle(g,target,u,v,r,.098,rgb,.7,32);
            for(int j=0;j<4;j++) {
                double angle=j*PI/2-spin;
                Vec3 inward=target.add(radial(u,v,angle).scale(r-.36));
                for(int sign=-1;sign<=1;sign+=2)
                    g.beam(inward,target.add(radial(u,v,angle+.18*sign).scale(r+.21)),.14,trim,.96);
            }
        }
        for(int j=0;j<12;j++) {
            double t=(j+1-left*.22+12)%12/12;
            Vec3 p=mount.lerp(target,t);
            if(p.lengthSqr()>5) g.beam(p,p.add(axis.scale(.42)),.14,rgb,.79);
        }
    }

    private static void burst(Radiance g,Vec3 p,Vec3 dir,double age,int rgb,int trim) {
        double glow=max(0,1-age/9)*visibility(p);
        if(glow<=0) return;
        Vec3 c=p.subtract(dir.scale(.12)), u=normal(dir), v=dir.cross(u);
        double front=1-exp(-age*.40);
        g.disc(c,2.65,rgb,glow*glow);
        g.star(c,1.63,rgb,glow);
        circle(g,c,u,v,.18+1.97*front,.19,rgb,glow*glow,24);
        // Golden-angle directions fill the hemisphere on the near side of the impact.
        for(int j=0;j<17;j++) {
            double t=(j+.5)/17.;
            Vec3 spark=radial(u,v,2.39996*j).scale(sqrt(1-t*t)).subtract(dir.scale(t));
            double r=(1.76+.88*sin(7.31*j))*front;
            Vec3 start=c.add(spark.scale(r*.63)).add(0,-age*age*.006,0);
            Vec3 end=c.add(spark.scale(r)).add(0,-age*age*.011,0);
            int color=j%3==0?trim:rgb;
            g.beam(start,end,.14,color,glow);
            if(j%2==0) g.star(end,.22,color,glow);
        }
    }
}
