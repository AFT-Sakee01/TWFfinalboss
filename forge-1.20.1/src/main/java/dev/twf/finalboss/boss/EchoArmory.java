package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Silhouettes at the forest horizon. Both ends are already camera relative. */
final class EchoArmory {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int GOLD=0xffcf46, JADE=0x2bff81, RED=0xff3228, WHITE=0xfff6dd,
            CYAN=0x69e8ff, PURPLE=0xbd63ff;
    private static final int[] BOTH={-1,1};

    private EchoArmory() {}
    private static double sat(double v) {return max(0,min(1,v));}
    private static Vec3 radial(double q) {return new Vec3(cos(q),0,sin(q));}

    static void draw(Radiance g,EchoPattern pattern,Vec3 roof,Vec3 ground,double age,double angle,double alpha,int seed) {
        if(age<=0 || age>=1 || alpha<.01) return;
        double u=age/.72;
        switch(pattern) {
            case NAGA -> serpent(g,roof,ground,u,angle,alpha,seed);
            case LICH -> mirrors(g,roof,ground,u,angle,alpha);
            case MINO -> cleave(g,roof,ground,u,angle,alpha,seed);
            case PHANTOM -> phantoms(g,roof,ground,u,angle,alpha);
            default -> {}
        }
    }

    private static Vec3 coil(Vec3 a,Vec3 b,double v,Vec3 side,Vec3 front,double phase) {
        double radius=sin(PI*v);
        return a.lerp(b,v).add(side.scale(radius*12*sin(v*10+phase)))
                .add(front.scale(radius*5*cos(v*10+phase))).add(0,2*radius*sin(v*17),0);
    }

    private static void serpent(Radiance g,Vec3 a,Vec3 b,double u,double angle,double alpha,int seed) {
        Vec3 side=g.left.scale(.78).add(radial(angle).scale(.32)).normalize();
        Vec3 front=side.cross(UP);
        Vec3 last=coil(a,b,sat(u),side,front,seed);
        double power=alpha*sat(u*10);
        if(u<1.03) {
            g.disc(last,4.9,JADE,.73*power);
            for(int s:BOTH) {
                Vec3 eye=last.add(g.left.scale(1.26*s));
                g.beam(eye,eye.add(g.left.scale(s*.93)).add(g.up.scale(.78)),.73,GOLD,power);
                g.beam(eye,eye.add(g.up.scale(-1.9)),.39,WHITE,power);
            }
        }
        for(int j=1;j<=17;j++) {
            double v=u-j*.029;
            if(v>=1) continue;
            Vec3 next=coil(a,b,sat(v),side,front,seed);
            double r=2.75*(1-j*.044);
            Vec3 edge=next.subtract(last).cross(last).normalize().scale(r);
            g.stroke(last,next,edge,edge.scale(.69),JADE,0x167f68,power,.78*power);
            Vec3 tip=last.lerp(next,.68);
            for(int s:BOTH) {
                Vec3 scale=last.add(edge.scale(s*.74));
                g.ribbon(scale,tip,edge.scale(.21),j%3==0?WHITE:GOLD,power*.84);
            }
            if(v<=0) break;
            last=next;
        }
    }

    private static void mirrors(Radiance g,Vec3 a,Vec3 b,double u,double angle,double alpha) {
        double open=sat(u*3.8)*sat((1.31-u)*3.5);
        for(int i=0;i<3;i++) {
            double q=angle+min(u,.56)*4.2+i*2*PI/3;
            Vec3 disk=a.add(g.left.scale(12*open*cos(q))).add(g.up.scale(6*open*sin(q)))
                    .add(radial(q).scale(4*open)).add(0,-6*open,0);
            Vec3 x=g.left.scale(3.3*open),y=g.up.scale(4.47*open);
            int color=i==1?GOLD:PURPLE;
            Vec3 prev=disk.add(x);
            for(int j=1;j<=12;j++) {
                double r=j*PI/6;
                Vec3 p=disk.add(x.scale(cos(r))).add(y.scale(sin(r)));
                g.beam(prev,p,j%3==0?.81:.49,color,alpha*open);
                prev=p;
            }
            g.beam(disk.subtract(y),disk.add(y),4.75*open,color,.42*alpha*open);
            g.star(disk,2.19*open,WHITE,alpha*open);
            double v=sat((u-.56)/.44);
            if(v>0) {
                Vec3 head=disk.lerp(b,v);
                g.stroke(head,disk,g.left.scale(1.64),g.left.scale(.33),WHITE,color,alpha*open,.46*alpha*open);
                g.beam(head,disk,.37,color,alpha*open);
            }
        }
    }

    // The wide blades face the camera while their haft turns in the plane of the swing.
    private static void axe(Radiance g,Vec3 p,double q,double size,int color,double alpha) {
        Vec3 h=g.left.scale(cos(q)).add(g.up.scale(sin(q))).scale(size);
        Vec3 d=g.up.scale(cos(q)).subtract(g.left.scale(sin(q))).scale(size);
        g.beam(p.subtract(h.scale(1.44)),p.add(h.scale(.37)),size*.166,WHITE,alpha);
        for(int s:BOTH) {
            Vec3 crest=p.add(d.scale(s*.82)),left=crest.subtract(h.scale(.68)),right=crest.add(h.scale(.46));
            g.stroke(p,crest,h.scale(.19),h.scale(.81),WHITE,color,alpha,alpha);
            g.beam(left,crest.add(d.scale(.144*s)),size*.126,color,alpha);
            g.beam(right,crest.add(d.scale(.144*s)),size*.126,WHITE,alpha);
        }
    }

    private static void cleave(Radiance g,Vec3 a,Vec3 b,double u,double angle,double alpha,int seed) {
        double v=sat(u),power=alpha*sat(10*u)*sat((1.23-u)*4.4);
        Vec3 blade=a.lerp(b,v*v).add(radial(angle).scale(9*sin(v*PI)));
        axe(g,blade,-1.57+PI*1.33*(1-v),7.3*sat(u*6),RED,power);
        Vec3 prev=blade;
        for(int i=1;i<=9;i++) {
            double f=i/9.;
            Vec3 p=blade.lerp(a,f).add(g.left.scale(4.1*sin(i*37.+seed)*sin(PI*f)));
            g.beam(prev,p,.82,RED,power*(1-f*.76));
            prev=p;
        }
        if(u>=1) for(int s:BOTH) {
            Vec3 p=b.add(g.left.scale(s*49*(u-1)));
            g.stroke(b,p,UP.scale(.82),UP.scale(5.8),RED,GOLD,power,.78*power);
        }
    }

    private static void phantoms(Radiance g,Vec3 a,Vec3 b,double u,double angle,double alpha) {
        Vec3 front=radial(angle),side=front.cross(UP).scale(.42).add(g.left).normalize();
        for(int i=0;i<6;i++) {
            double v=sat(u),offset=i-2.5;
            double span=sin(PI*min(.5,v))*sat(abs(1-u)*4.5);
            Vec3 target=b.add(side.scale(offset*5.2*span)).add(0,1.4*abs(offset)*span,0);
            Vec3 p=a.lerp(target,1-pow(1-v,2)).add(front.scale(-11*sin(v*PI)+36*max(0,u-1)));
            double power=alpha*sat(u*8)*sat((1.33-u)*3.1);
            int color=i%2==0?CYAN:PURPLE;
            axe(g,p,u*11+offset*.57,2.86*sat(u*6),color,power);
            Vec3 tail=p.subtract(front.scale(11*v)).add(0,9*v*(1-v),0);
            g.stroke(p,tail,UP.scale(1.38),Vec3.ZERO,color,PURPLE,power,0);
        }
    }
}
