package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.PatternGeometry.trajectory;
import static java.lang.Math.*;

/** Analytic wakes attached to moving sockets. Times are in ticks and distances in world blocks. */
final class KineticWake {
    private static final Vec3 UP=new Vec3(0,1,0), X=new Vec3(1,0,0);
    private static final int WHITE=0xfffaff;
    private KineticWake() {}

    private static Vec3 tangent(Fx.Cue kind, Vec3 a, Vec3 b, double u) {
        return trajectory(kind,a,b,min(1,u+.012)).subtract(trajectory(kind,a,b,max(0,u-.012))).normalize();
    }

    // The wake starts at the pommel, not the tip, and follows past positions of the same socket.
    private static Vec3 socket(Fx.Cue kind,Vec3 a,Vec3 b,double u) {
        Vec3 p=trajectory(kind,a,b,u);
        return switch(kind) {
            case PIN -> p.subtract(tangent(kind,a,b,u).scale(3.4));
            case DART, HEAVY_DART -> p.subtract(b.subtract(a).normalize().scale(kind==Fx.Cue.DART?1.55:2.45));
            case PLUNGE -> p.add(0,1.36,0);
            default -> p;
        };
    }

    private static int mix(int a,int b,double u) {
        int k=max(0,min(256,(int)(u*256)));
        int rb=((a&0xff00ff)*(256-k)+(b&0xff00ff)*k)>>>8;
        int green=((a&0xff00)*(256-k)+(b&0xff00)*k)>>>8;
        return (rb&0xff00ff)|(green&0xff00);
    }

    static void trail(Radiance g,Fx.Cue kind,Vec3 a,Vec3 b,int rgb,double age,int ttl,double alpha) {
        boolean plunge=kind==Fx.Cue.PLUNGE, pin=kind==Fx.Cue.PIN;
        double life=switch(kind) {
            case PIN -> 10;
            case BOUNCE, SHELL, PLUNGE -> 8;
            case DRAW -> 3;
            default -> min(6,ttl*.8);
        };
        if(age<=0 || age>=ttl+life || a.distanceToSqr(b)<.0001) return;
        double width=switch(kind) {
            case PLUNGE -> .72;
            case PIN -> .32;
            case HEAVY_DART, SHELL, BOUNCE -> .245;
            case DRAW -> .061;
            case DART, BOLT -> .115;
            default -> .17;
        };
        int n=plunge||pin?22:13;
        int cool=(rgb&255)>(rgb>>16&255)?0x522bfa:0xf13b26;
        double first=min(1,age/ttl),last=max(0,(age-life)/ttl);
        Vec3 axis=b.subtract(a).normalize();
        Vec3 side=axis.cross(abs(axis.y)>.94?X:UP).normalize(),normal=axis.cross(side);
        Vec3 prev=null,prevEdge=null,prevTwist=null,prevTwin=null;
        int prevColor=0, prevHalo=0;
        double prevPower=0;
        for(int j=0;j<=n;j++) {
            double u=first+(last-first)*j/n;
            double f=(age-u*ttl)/life;
            double heat=max(0,1-f);
            Vec3 point=socket(kind,a,b,u);
            Vec3 dir=tangent(kind,a,b,u), edge=dir.cross(point);
            if(edge.lengthSqr()<.000001) edge=side;
            else edge=edge.normalize();
            if(prevEdge!=null && prevEdge.dot(edge)<0) edge=edge.reverse();
            double widthHere=min(point.length()*.066,width*pow(heat,.72));
            edge=edge.scale(widthHere);
            double travel=max(0,min(1,u*ttl*.32));
            double phase=u*ttl*.86+age*.34;
            double r=travel*width*(1.06+2.05*f)*heat;
            Vec3 radial=side.scale(cos(phase)).add(normal.scale(sin(phase)));
            Vec3 twist=point.add(radial.scale(r)), twin=point.subtract(radial.scale(r*.84));
            // Fade near the eye before clipping. This leaves space to watch the next volley.
            double power=alpha*heat*min(1,max(0,(point.length()-.4)*.77));
            if (plunge) power*=.63;
            int color=f<.32?mix(WHITE,rgb,f/.32):mix(rgb,cool,(f-.32)/.68);
            // Share the halo tint at each joint, even when viewed along a nearly vertical lance.
            int halo=mix(rgb,cool,f);
            if (j==0 && age<ttl && (pin || kind==Fx.Cue.HEAVY_DART)) {
                g.disc(point,width*2.15,rgb,power*.72);
                g.disc(point,width*.74,WHITE,power*.9);
            }
            if (prev!=null) {
                g.stroke(prev,point,prevEdge,edge,prevColor,color,prevPower,power);
                if (g.intensity>.001 && g.spread>.001) {
                    double k=3.6*g.spread;
                    g.stroke(prev,point,prevEdge.scale(k),edge.scale(k),prevHalo,halo,
                            prevPower*.41*g.intensity,power*.41*g.intensity);
                }
                g.beam(prevTwist,twist,widthHere*.56,rgb,power*.93);
                if(plunge||pin||kind==Fx.Cue.SHELL||kind==Fx.Cue.HEAVY_DART)
                    g.beam(prevTwin,twin,widthHere*.37,WHITE,power*.78);
                if (j%3==0 && r>.016) {
                    Vec3 spark=point.add(radial.scale(1.6*r));
                    g.beam(spark,spark.subtract(dir.scale(.16+r)),min(.14,width*.54),rgb,power);
                }
            }
            prev=point;prevEdge=edge;prevColor=color;prevHalo=halo;prevPower=power;
            prevTwist=twist;prevTwin=twin;
        }
    }

    static void dart(KnightClient.Mesh m,Radiance g,Vec3 head,Vec3 dir,boolean heavy,int rgb) {
        Vec3 side=dir.cross(UP);
        double length=heavy?2.45:1.55;
        Vec3 tail=head.subtract(dir.scale(length));
        m.beam(head,tail,heavy?.17:.092,0xff37264c);
        g.beam(head,tail,heavy?.34:.19,rgb,.91);
        for(int i=0;i<4;i++) {
            Vec3 wing=i%2==0?side:UP;
            Vec3 p=head.subtract(dir.scale(length*.44)).add(wing.scale((i<2?1:-1)*length*.096));
            g.beam(head,p,.14,WHITE,.87);
            g.beam(p,head.lerp(tail,.31),.12,rgb,.99);
        }
        g.star(head,heavy?.41:.19,rgb,.95);
    }

    static void hooves(KnightClient.Mesh m,Radiance g,Vec3 from,Vec3 to,Vec3 dir,int rgb,double age,int ttl) {
        Vec3 across=dir.cross(UP);
        // Keep a footprint pinned to its actual stride point after the horse has passed.
        int beats=min(9,max(3,(int)ceil(from.distanceTo(to)/3.65)));
        for(int i=0;i<beats;i++) {
            double at=(i+.34)/beats;
            double t=age-at*ttl;
            if (t<0 || t>11) continue;
            Vec3 hit=from.lerp(to,at).add(across.scale((i%2==0?1:-1)*.39));
            GroundImpact.draw(m,g,hit.subtract(dir).add(0,.69,0),hit,rgb,t,11);
        }
    }
}
