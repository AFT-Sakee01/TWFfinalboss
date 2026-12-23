package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Each attack is an animated set of edges. The wire format carries two anchors,
 * a motif and a clock. Both sides evaluate these points in the same order. */
final class LastThread {
    static final int SCISSORS=0, NOOSE=1, BRANCH=2, CLOCK=3, VERDICT=4, WAKE=5;
    private static final Vec3 UP=new Vec3(0,1,0);
    interface Visitor { void strand(int index,Vec3[] points,double radius,boolean live); }
    static int kind(int key) { return key&7; }
    static int key(int kind,int wave,boolean hard) { return kind | wave<<3 | (hard?32:0); }
    static int clockWind(boolean hard) { return hard?16:17; }
    private static int arm(int key) {
        boolean hard=(key&32)!=0;
        return switch(kind(key)) {
            case SCISSORS -> hard?10:14;
            case NOOSE -> hard?11:15;
            case BRANCH -> hard?13:19;
            case CLOCK -> clockWind(hard)+1;
            case VERDICT -> hard?10:16;
            default -> 18;
        };
    }
    static int end(int key) {
        boolean hard=(key&32)!=0;
        return switch(kind(key)) {
            case BRANCH -> hard?21:27;
            case VERDICT -> hard?33:46;
            case CLOCK -> hard?47:49;
            case NOOSE,SCISSORS -> hard?43:48;
            default -> 44;
        };
    }
    static double intensity(int key,double t) {
        return clamp((t+.5)/5)*clamp((end(key)+1-t)/3);
    }
    private static double clamp(double t) { return min(1,max(0,t)); }
    private static Vec3 arc(Vec3 x,Vec3 y,double a,double r) {
        return x.scale(r*cos(a)).add(y.scale(r*sin(a)));
    }

    // Collision sweeps each vertex along the chord between server ticks.
    // Render that chord too, including during the reversal of a tight loop.
    static void sample(Vec3 a,Vec3 b,int key,double t,Visitor out) {
        int tick=(int)ceil(t);
        if(tick==t) {
            visit(a,b,key,tick,out);
            return;
        }
        Vec3[][] before=new Vec3[4][];
        visit(a,b,key,tick-1,(j,p,r,on)->before[j]=p);
        visit(a,b,key,tick,(j,p,r,on)->{
            // Forks are anchored to the finished trunk in visit(). Don't
            // overwrite it while the rest of the roots are being generated.
            Vec3[] line=before[j];
            for(int i=0;i<p.length;i++) line[i]=line[i].lerp(p[i],1+t-tick);
            out.strand(j,line,r,on);
        });
    }

    static void visit(Vec3 a,Vec3 b,int key,double t,Visitor out) {
        int wave=(key>>3)&3;
        boolean hard=(key&32)!=0;
        double flip=(wave&1)==0?1:-1;
        Vec3 axis=b.subtract(a).normalize();
        if(axis.lengthSqr()<.5) axis=UP;
        Vec3 x=Starfall.tangent(axis), y=axis.cross(x);
        switch(kind(key)) {
            case SCISSORS -> {
                // Two inward cuts meet at the original lock, twist past
                // each other, then pull apart at different elevations.
                double slash=(t-(hard?22:27))*(hard?1.68:1.29);
                for(int j=0;j<2;j++) {
                    double sign=j==0?1:-1, turn=flip*(sign*.59+.43*sin(t*.095)+wave*.46);
                    Vec3 u=arc(x,y,turn,1), v=axis.cross(u);
                    Vec3[] p=new Vec3[29];
                    for(int i=0;i<p.length;i++) {
                        double s=(i-14)/14.;
                        double edge=sign*(slash+10*s*s)+3.1*sin(s*4+t*.06)*s;
                        p[i]=a.add(u.scale(34*s)).add(v.scale(edge))
                                .add(axis.scale(-1.35*s+4.6*sin(s*3.8+sign*t*.16)*s));
                    }
                    out.strand(j,p,hard?1.12:.96,t>=arm(key) && t<=end(key)-3);
                }
            }
            case NOOSE -> {
                // Ragged, open loops, pulling in from opposite sides of the lock.
                for(int j=0;j<2;j++) {
                    double sign=j==0?1:-1;
                    double close=hard?26+j*10:31+j*9;
                    double radius=min(19,(close-t)*(hard?1.12:.92));
                    Vec3[] p=new Vec3[33];
                    for(int i=0;i<p.length;i++) {
                        double s=i/32., angle=flip*(sign*(s*5.71+t*.083)+j*1.2);
                        double r=radius*(1+.18*sin(3*angle+.12*t)+.10*cos(5*angle+1.9*j));
                        double lift=sign*min(1,abs(radius)/9)*(3.8*sin(2*angle+t*.076)+6*(s-.5));
                        p[i]=a.add(arc(x,y,angle,r)).add(axis.scale(lift));
                    }
                    out.strand(j,p,1.09,t>=arm(key)+j*4 && t<=end(key)-2);
                }
            }
            case BRANCH -> {
                // A single wandering stroke forks into three asymmetrical roots.
                int fire=arm(key);
                double snap=clamp((fire-t)/7)*6;
                Vec3[] trunk=new Vec3[19];
                for(int i=0;i<trunk.length;i++) {
                    double s=(i-9)/9.;
                    double jag=sin(i*4.29+wave)*1.45+sin(i*1.34+.12*t)*2.6;
                    trunk[i]=a.add(y.scale(22*s)).add(x.scale(s*jag+flip*snap))
                            .add(axis.scale(s*(1.3*cos(i*1.65)-3*s)));
                }
                boolean live=t>=fire && t<=fire+5;
                out.strand(0,trunk,.94,live);
                for(int j=0;j<3;j++) {
                    Vec3[] p=new Vec3[11];
                    Vec3 root=trunk[5+j*3];
                    for(int i=0;i<p.length;i++) {
                        double s=i/10., d=j==1?-1:1;
                        p[i]=root.add(x.scale(d*s*(15+j*2.3+2*sin(i*1.84))))
                                .add(y.scale(s*(j*7-8+2*sin(i*4.1+t*.54))))
                                .add(axis.scale(s*(-5+3*cos(i*.96+1.2*j))));
                    }
                    out.strand(1+j,p,.78,live);
                }
            }
            case CLOCK -> {
                // One lash leaves a full sector for a pilot changing altitude.
                double elapsed=max(0,t-clockWind(hard)), turn=PI*elapsed/(hard?30:33);
                Vec3[] p=new Vec3[26];
                for(int i=0;i<p.length;i++) {
                    double s=i/25., r=36*s;
                    double az=flip*(turn*1.86-3.4*s*s)+.61;
                    p[i]=a.add(arc(x,y,az,r)).add(axis.scale(s*(5.8*sin(az*2+turn)-2.4)));
                }
                out.strand(0,p,1.02,t>=arm(key) && t<=end(key)-3);
            }
            case VERDICT -> {
                // The eye of the storm is empty. The ribbons twist in, pass
                // through the marked height, and leave via the opposite pole.
                double period=hard?33:44;
                double u=clamp(t/period);
                int count=hard?3:2;
                for(int j=0;j<count;j++) {
                    Vec3[] p=new Vec3[33];
                    double sign=j==1?-1:1;
                    for(int i=0;i<p.length;i++) {
                        double s=(i-16)/16.;
                        double ang=flip*(t*(hard?.197:.125)*sign+s*(3.6+3*u))+j*2.19;
                        double r=(hard?2.45:4.2)+(1-u)*13.5+7*s*s+1.6*sin(ang*1.63+j)*s;
                        p[i]=b.add(arc(x,y,ang,r)).add(axis.scale(19*s+2.2*sin(ang+t*.12)));
                    }
                    out.strand(j,p,1.08,t>=arm(key) && t<=period);
                }
            }
            case WAKE -> {
                // Two streaming edges follow the leading pair, then bend
                // inwards and slice across the hoofprints they just left.
                double run=LastRide.SPEED*(max(14,t)-27-.92);
                Vec3 side=LastRide.flank(axis);
                for(int j=0;j<2;j++) {
                    Vec3[] p=new Vec3[22];
                    double sign=j==0?1:-1;
                    for(int i=0;i<p.length;i++) {
                        double s=i/21.;
                        p[i]=a.add(axis.scale(run-19*s)).add(side.scale(sign*(LastRide.PITCH-10*s+.65*sin(8*s+t*.16)*s)))
                                .add(0,1.24*sin(5.8*s+j*.33)+.31*sin(t*.4),0);
                    }
                    out.strand(j,p,1.03,t>=arm(key) && t<=41);
                }
            }
        }
    }

    private static double distance2(Vec3 a,Vec3 b) {
        Vec3 edge=b.subtract(a);
        return a.add(edge.scale(clamp(-a.dot(edge)/max(1e-10,edge.lengthSqr())))).lengthSqr();
    }
    // In the moving pilot's frame, the distance to a line segment can
    // decrease no faster than the faster endpoint. Bisect ambiguous
    // intervals until at most 1/128 block of conservative error remains.
    private static boolean sweep(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double speed,double r,int depth) {
        Vec3 u=a.lerp(c,.5), v=b.lerp(d,.5);
        double dist=distance2(u,v);
        if(dist<=r*r) return true;
        double half=speed*.5;
        if(dist>(r+half)*(r+half)) return false;
        if(half<=1./128 || depth>=13) return true;
        return sweep(a,b,u,v,half,r,depth+1) || sweep(u,v,c,d,half,r,depth+1);
    }
    static boolean crosses(Vec3 from,Vec3 to,Vec3 a0,Vec3 b0,Vec3 a1,Vec3 b1,double r) {
        Vec3 a=a0.subtract(from), b=b0.subtract(from), c=a1.subtract(to), d=b1.subtract(to);
        if(min(min(a.x,b.x),min(c.x,d.x))>r || max(max(a.x,b.x),max(c.x,d.x))< -r
                || min(min(a.y,b.y),min(c.y,d.y))>r || max(max(a.y,b.y),max(c.y,d.y))< -r
                || min(min(a.z,b.z),min(c.z,d.z))>r || max(max(a.z,b.z),max(c.z,d.z))< -r) return false;
        if(distance2(a,b)<=r*r || distance2(c,d)<=r*r) return true;
        return sweep(a,b,c,d,sqrt(max(a.distanceToSqr(c),b.distanceToSqr(d))),r,0);
    }

    final int key;
    private final Vec3 a,b;
    private final Vec3[][] previous=new Vec3[4][];
    private boolean spent;
    private int lastTick=-1;
    LastThread(int motif,int wave,boolean hard,Vec3 a,Vec3 b) {
        this.key=key(motif,wave,hard);
        this.a=a; this.b=b;
    }
    boolean step(Fx fx,int t,Vec3 from,Vec3 to) {
        if(t<0 || t>end(key)) return false;
        fx.shape(Fx.Kind.LAST_THREAD,a,b,key,t);
        // The client draws the wind-up. Reconstruct its final tick only
        // when the first live sweep needs the previous endpoints.
        if(spent || t<arm(key)) return false;
        if(lastTick!=t-1 && t>0) visit(a,b,key,t-1,(j,p,r,on)->previous[j]=p);
        visit(a,b,key,t,(j,p,r,on)->{
            Vec3[] old=previous[j];
            previous[j]=p;
            if(!on || spent || old==null) return;
            for(int i=1;i<p.length;i++) {
                if(crosses(from,to,old[i-1],old[i],p[i-1],p[i],r)) {
                    spent=true;
                    break;
                }
            }
        });
        lastTick=t;
        return spent;
    }
}
