package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Camera-relative blade geometry. One server shape reconstructs every arm and its short wake. */
final class AftershockArt {
    private static final Vec3 UP=new Vec3(0,1,0);
    private AftershockArt() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Shape shape,Vec3 root,Vec3 center,float time,double alpha) {
        int arms=shape.color()>>>8, radius=shape.color()&255;
        if(arms!=Aftershock.CROSS && arms!=Aftershock.STAR) return;
        boolean sun=arms==Aftershock.CROSS;
        int hot=sun?0xfff8c6:0xe8fdff, mid=sun?0xffbd37:0x65dfff, dusk=sun?0xe54d19:0x8951ff;
        double age=shape.width()+time-floor(time);
        double flash=alpha*max(0,1-age/9);
        Vec3 base=root.add(0,.08,0);
        if(flash>0) {
            g.pool(base,2.1+age*.33,dusk,.79*flash);
            g.ring(base,.45+age*.55,.4,hot,.8*flash);
            g.star(base.add(0,.8,0),1.5,mid,flash);
        }
        double half=Aftershock.width(arms);
        for(int i=0;i<arms;i++) {
            Vec3 head=Aftershock.offset(arms,i,age);
            Vec3 p=base.add(head), d=p.subtract(center);
            double edge=max(abs(d.x),abs(d.z))-radius;
            if(edge>6 || p.dot(g.look)<-8) continue;
            double light=alpha*min(1,max(0,(5-edge)*.21))*min(1,.32+age*.31);
            Vec3 front=head.subtract(Aftershock.offset(arms,i,age-.5)).normalize();
            if(front.lengthSqr()<.1) continue;
            Vec3 across=front.cross(UP);
            // A thick luminous prow with two hooked tips. The tips end at the hit width.
            Vec3 last=null, heel=null;
            for(int j=-8;j<=8;j++) {
                double u=j/8., arc=1-u*u;
                Vec3 foot=p.add(across.scale(u*half)).add(front.scale(.17-.64*u*u));
                Vec3 crest=foot.add(0,.26+1.33*arc+.16*sin(.81*age+3*u)*arc,0)
                        .add(front.scale(.18*arc));
                if(last!=null) {
                    m.quad(heel,foot,crest,last,((int)(195*light)<<24)|mid);
                    g.stroke(heel,foot,UP.scale(.33),UP.scale(.33),dusk,mid,light,light);
                    g.stroke(last,crest,UP.scale(.29),UP.scale(.29),hot,hot,light,light);
                    g.beam(last,crest,.12,hot,light);
                    if(j%4==0) g.beam(foot,crest,.095,hot,.91*light);
                }
                last=crest;
                heel=foot;
            }
            g.star(p.add(0,.89,0),.6,hot,light);
            g.pool(p,1.14,mid,.65*light);
            // Trails remember the same past positions as the swept collision. No persistent floor lanes.
            for(int k=-1;k<=1;k++) {
                Vec3 prev=null;
                for(int j=0;j<=9;j++) {
                    double t=age-j*.58;
                    if(t<0) break;
                    double u=1-j/9.;
                    Vec3 at=base.add(Aftershock.offset(arms,i,t)).add(across.scale(k*half*.77*u))
                            .add(0,(k==0?1.25:.44)*u+.12*sin(j+k+age),0);
                    if(prev!=null) {
                        g.stroke(prev,at,UP.scale((u+.11)*.76),UP.scale(u*.76),mid,dusk,light*(u+.11)*.84,light*u*.81);
                        g.beam(prev,at,.085+u*.074,k==0?hot:mid,light*u);
                    }
                    prev=at;
                }
            }
            for(int j=0;j<10;j++) {
                double t=(age+7*j+13*i)%6, f=t/6;
                if(age<t) continue;
                Vec3 q=base.add(Aftershock.offset(arms,i,age-t)).add(across.scale((j%2==0?1:-1)*(.44+.15*t)))
                        .add(0,4*f*(1-f)*(.44+.22*(j%5)),0);
                g.beam(q,q.add(front.scale(-.24)).add(0,.43*(2*f-1),0),.098,mid,light*(1-f));
                g.disc(q,.093,hot,light*(1-f));
            }
        }
    }
}
