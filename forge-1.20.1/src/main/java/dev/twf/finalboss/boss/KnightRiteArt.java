package dev.twf.finalboss.boss;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** The lance and shield are interpolated on the same skeleton as the mount.
 * Particle orbits, torn edges and luminous wakes never occupy network slots. */
final class KnightRiteArt {
    private static final int ICE=0x60eaff, BLUE=0x4c79ff, ULTRA=0x9352ff, PINK=0xff85dc,
            GOLD=0xffc75c, FIRE=0xff6329, WHITE=0xf5fcff;
    private static final double TURN=2*PI, GOLDEN=2.3999632297;
    private static final Vec3 UP=new Vec3(0,1,0);
    private final KnightClient.Mesh m;
    private final Radiance g;
    private final Vec3 foot,anchor,forward,right;
    private final float yaw;
    private final double t,opacity;

    static void draw(KnightClient.Mesh m,Radiance g,Vec3 eye,Fx.Shape s,float partial,double alpha) {
        int stage=s.color()&7;
        var level=Minecraft.getInstance().level;
        if(level==null || alpha<.01) return;
        Vec3 foot=s.a().subtract(eye), anchor=s.b().subtract(eye);
        float yaw=0, age=(float)max(0,s.width()-1+partial);
        if(level.getEntity(s.color()>>>3) instanceof ApocalypseKnight k) {
            if(k.ritual()!=stage) return;
            // The tracked mount supplies its own continuous clock. A late FX packet
            // must not dim the arch in the middle of a weapon swing.
            alpha=1;
            age=k.ritualAge(k.tickCount+partial);
            foot=k.getPosition(partial).subtract(eye);
            yaw=Mth.rotLerp(partial,k.yRotO,k.getYRot());
            anchor=RitualPose.socket(stage,age,foot,yaw,stage==2);
        }
        var art=new KnightRiteArt(m,g,foot,anchor,yaw,age,alpha);
        switch(stage) {
            case 1 -> art.arrival();
            case 2,3 -> art.eclipse(stage==2);
            case 4,5 -> art.flight(stage==5);
            case 6 -> art.fracture();
        }
    }
    private KnightRiteArt(KnightClient.Mesh mesh,Radiance light,Vec3 feet,Vec3 socket,float rotation,float age,double a) {
        m=mesh; g=light; foot=feet; anchor=socket; yaw=rotation; t=age; opacity=a;
        forward=Vec3.directionFromRotation(0,yaw);
        right=UP.cross(forward);
    }
    private static double unit(double u) { return max(0,min(1,u)); }
    private static double ramp(double v,double lo,double hi) {
        double u=unit((v-lo)/(hi-lo)); return u*u*(3-2*u);
    }
    private static int paint(int color,double a) { return color|((int)(unit(a)*255)<<24); }
    private Vec3 at(Vec3 p,double x,double y,double z) {
        return p.add(right.scale(x)).add(0,y,0).add(forward.scale(z));
    }
    private Vec3 dial(Vec3 p,double a,double r) { return at(p,r*cos(a),r*sin(a),0); }
    private static Vec3 polar(double angle,double r,double y) { return new Vec3(cos(angle)*r,y,sin(angle)*r); }
    private void arc(Vec3 center,double a,double span,double r,double width,int color,double light) {
        if(light<.01 || r<.03) return;
        int n=max(5,(int)ceil(abs(span)*9));
        Vec3 last=dial(center,a,r);
        for(int j=1;j<=n;j++) {
            Vec3 next=dial(center,a+span*j/n,r);
            g.beam(last,next,width,color,light);
            last=next;
        }
    }
    private void shard(Vec3 a,Vec3 b,double w,int hue,double light) {
        if(light<.01 || b.dot(g.look)<.2 || b.lengthSqr()<.49) return;
        Vec3 d=b.subtract(a), side=d.cross(b).normalize().scale(min(b.length()*.049,w));
        Vec3 middle=b.lerp(a,.34);
        m.quad(a,middle.add(side),b,middle.subtract(side),paint(hue,light*.87));
        g.stroke(b,a,side.scale(.74),Vec3.ZERO,WHITE,hue,.96*light,.24*light);
        g.beam(b,a.subtract(d.scale(.52)),w*1.64,hue,.62*light);
    }

    // The arch assembles in staggered courses, then the stones pull apart with the pulse.
    // Keep the joints perpendicular to the ellipse, including the tall opening rift.
    private void arch(Vec3 c,double rx,double ry,double turn,double release,int hue,double light) {
        if(light<.04 || c.lengthSqr()>112*112 || c.dot(g.look)<-ry-3) return;
        double size=min(rx,ry)*.083;
        double spread=release*release+pow(1-ramp(t,1,12),2);
        for(int i=0;i<12;i++) {
            double angle=turn+i*PI/6;
            double pulse=.5+.5*cos(i*PI/3-.24*t);
            for(int j=-1;j<=1;j++) {
                boolean key=j==0;
                double a=angle+j*.158;
                Vec3 x=right.scale(rx*sin(a)).add(0,-ry*cos(a),0).normalize();
                Vec3 y=forward.cross(x);
                double drift=spread*(2.7+1.9*sin(i*5.3+j*2.6));
                Vec3 p=at(c,rx*cos(a),ry*sin(a),size*(key?.42:-.06)+drift*cos(i*3.7));
                p=p.add(y.scale(drift+size*(key?.06+.14*pulse:-.16)));
                if(p.dot(g.look)<0) continue;
                double visible=light*unit((p.length()-1.6)/3);
                double s=size*(1-.42*release);
                TowerMasonry.brick(m,p,x.scale(s*(key?1.06:.63)),y.scale(s*(key?1:.49)),
                        forward.scale(s*.48),key?i:-1,hue,visible);
                if(key) {
                    Vec3 rim=p.add(y.scale(s*1.07));
                    g.beam(rim.subtract(x.scale(s*.86)),rim.add(x.scale(s*.86)),s*.37,hue,visible*pulse);
                    g.disc(rim,s*1.9,hue,visible*.52*pulse);
                }
            }
        }
    }
    private void arrival() {
        double wake=ramp(t,0,10)*(1-ramp(t,25,43))*opacity;
        if(wake>.003) {
            // The edge remains anchored at the portal as the rider banks away.
            Vec3 center=foot.subtract(KnightRite.entry(Vec3.ZERO,t)).add(0,18.4,-13.9);
            double open=.055+.945*ramp(t,0,12)*(1-ramp(t,27,43));
            arch(center,5.07*open,6.91,.013*t,ramp(t,27,40),ICE,wake*ramp(open,.43,.94));
            Vec3 prev=null;
            for(int j=0;j<=80;j++) {
                double a=j*TURN/80;
                double r=1+.046*sin(9*a+.14*t)+.032*cos(17*a-t*.1);
                Vec3 p=at(center,4.25*open*r*cos(a),6*r*sin(a),.22*sin(5*a+t*.17));
                if(prev!=null) {
                    m.quad(center,prev,p,p,paint(0x170839,wake*.91));
                    g.beam(prev,p,.67,ULTRA,wake);
                    g.beam(prev,p,.17,WHITE,wake);
                }
                prev=p;
                if(j%4==0) {
                    Vec3 tip=at(center,5.55*open*cos(a),7*sin(a),.28);
                    shard(p,tip,.17,j%8==0?ICE:ULTRA,wake);
                }
            }
            for(int i=0;i<55;i++) {
                double a=GOLDEN*i+t*.019, r=.9*sqrt((i+.5)/55);
                Vec3 star=at(center,4.25*r*cos(a)*open,5.9*r*sin(a),.36);
                g.star(star,.13+.14*sin(i*1.38+t*.19),i%2==0?ICE:PINK,wake*.83);
            }
            for(int i=0;i<3;i++) arc(center,TURN*i/3+t*.073,1.4,6.7,.19,ICE,wake);
        }
        double ride=ramp(t,6,18)*(1-ramp(t,47,56))*opacity;
        if(ride>.01) for(int i=0;i<6;i++) {
            Vec3 last=null;
            for(int j=0;j<=18;j++) {
                double u=j/18., a=t*.13+i*TURN/6-u*2.1;
                Vec3 p=foot.add(KnightRite.entry(Vec3.ZERO,max(0,t-u*18)).subtract(KnightRite.entry(Vec3.ZERO,t)));
                p=at(p,cos(a)*(.75+u*1.8),1.65+sin(a)*(.67+u),-.65-u*1.7);
                if(last!=null) g.beam(last,p,.49-.36*u,i%2==0?BLUE:ULTRA,ride*(1-u));
                last=p;
            }
        }
        double age=t-KnightRite.LAND;
        if(age>=0) {
            double v=unit(age/27), fade=opacity*(1-v);
            for(int j=0;j<2;j++)
                g.ring(foot.add(0,.18+.07*j,0),(.93-.22*j)*(1+23*v*(2-v)),.67-.34*j,j==0?ICE:ULTRA,fade);
            for(int i=0;i<56;i++) {
                double a=i*GOLDEN, h=(3.6+3.3*cos(2.67*i))*4*v*(1-v);
                Vec3 p=foot.add(polar(a,(6+11*abs(sin(i)))*v,.17+h));
                shard(p.subtract(polar(a,.91,(1-2*v)*1.29)),p,.07+i%4*.036,i%3==0?ICE:ULTRA,fade);
            }
            g.star(anchor,1.8,ICE,opacity*ramp(t,53,61)*(1-ramp(t,62,74)));
        }
    }
    private void eclipse(boolean moon) {
        int hue=moon?ICE:GOLD, shade=moon?BLUE:FIRE;
        double life=ramp(t,1,12)*(1-ramp(t,31,40))*opacity;
        double charge=ramp(t,3,23), burst=ramp(t,23,40);
        Vec3 c=at(foot,0,4.1+charge*1.05,-3.45);
        double radius=1.15+3.45*charge+burst*3;
        arch(c,radius+.77,radius+.77,(moon?-.024:.024)*t,burst,hue,life);
        // Forge the far side of the sky disc from the active weapon.
        for(int i=0;i<7;i++) {
            double a=TURN*i/7+t*(moon?.068:-.083);
            Vec3 end=dial(c,a,radius);
            Vec3 last=anchor;
            for(int j=1;j<=12;j++) {
                double u=j/12., curve=sin(PI*u);
                Vec3 p=at(anchor.lerp(end,u),-sin(a)*2.3*curve,cos(a)*1.96*curve,-curve);
                double hot=unit(1-abs((t*.085+i*.26)%1-u)*5);
                g.beam(last,p,.095+.24*hot,i%2==0?hue:shade,life*(.18+.82*hot));
                last=p;
            }
        }
        g.star(anchor,1.95,hue,life);
        Vec3 p0=null,q0=null;
        for(int i=0;i<=72;i++) {
            double a=TURN*i/72;
            Vec3 edge=dial(c,a,radius);
            double frac=moon?.66+.34*cos(a+.42):.88+.033*sin(14*a+t*.21);
            Vec3 inner=dial(c,a,radius*frac);
            if(i!=0) {
                m.quad(c,q0,inner,inner,paint(moon?0x132466:0x511337,.65*life));
                m.quad(q0,p0,edge,inner,paint(hue,(moon?.76:.95)*life));
                g.beam(edge,p0,.46,hue,life);
                g.beam(inner,q0,.2,WHITE,.71*life);
            }
            p0=edge; q0=inner;
        }
        if(moon) {
            for(int i=0;i<3;i++) {
                double a=TURN*i/3-t*.094, r=radius+1.1+i*.32;
                arc(c,a,1.47,r,.29,i==1?WHITE:ICE,life);
                g.star(dial(c,a,r),1.22,WHITE,life);
            }
        } else {
            for(int i=0;i<24;i++) {
                double a=TURN*i/24+.027*t;
                Vec3 tip=dial(c,a+.11,radius+.68+abs(sin(i*3.73+.13*t))*2.6);
                shard(dial(c,a-.062,radius),tip,.27,i%2==0?GOLD:FIRE,life);
            }
        }
        if(t>23) {
            double a=(t-23)/17.;
            for(int i=0;i<32;i++) {
                double ang=TURN*i/32+t*.037;
                Vec3 p=at(dial(c,ang,radius+15*a),0,0,sin(i*2.73)*a*6);
                Vec3 last=dial(c,ang-.062,radius+15*a-2.4);
                shard(last,p,.19,i%3==0?WHITE:hue,life);
            }
            arc(c,0,TURN,radius+15*a,.76,shade,life);
        }
    }
    private void flight(boolean finalPhase) {
        double k=ramp(t,0,12)*(1-ramp(t,32,40))*opacity;
        int hue=finalPhase?PINK:ICE, shade=finalPhase?ULTRA:GOLD;
        double strike=ramp(t,17,29);
        Vec3 back=at(foot,0,2,-2.1);
        if(finalPhase) {
            // The three horsemen ride out of their own clock marks and fold
            // into the real saddle. The hands lock together at the toll.
            double spread=1-ramp(t,14,22), r=6.25+3*strike;
            arch(back,r+.88,r+.88,PI/12+(1-strike)*(1-strike)*1.4,strike,PINK,k);
            for(int i=0;i<12;i++) {
                double a=TURN*i/12+(1-strike)*(1-strike)*1.4;
                arc(back,a,.45,r,.21,ULTRA,.95*k);
                shard(dial(back,a,r+.35),dial(back,a,r-(i%3==0?1.6:.67)),.17,hue,k);
            }
            for(int i=0;i<2;i++) {
                double a=PI/2+(i==0?3.9:-2.55)*(1-ramp(t,0,20));
                g.beam(back,dial(back,a,r*(i==0?.6:.87)),.48,i==0?GOLD:WHITE,k);
            }
            if(t<22 && k>.005) for(int i=-1;i<=1;i++) {
                Vec3 p=at(foot,i*7*spread,(i==0?5.92:1.2)*spread,-4.6*spread);
                m.p.pushPose();
                m.p.translate(p.x,p.y,p.z);
                m.p.mulPose(Axis.YP.rotationDegrees(-yaw-90-i*22));
                float ghost=m.ghost;
                m.ghost=(float)(.78*k*spread);
                KnightModel.draw(m,(float)(t+i*3),true,false,Celestial.STARS);
                m.ghost=ghost;
                m.p.popPose();
                g.beam(p.add(0,1.9,0),foot.add(0,2,0),.35,hue,spread*k);
            }
        } else {
            for(int i=0;i<3;i++) {
                double lift=(t*.031+i*.33)%1;
                double radius=2+5*lift+strike*4.5;
                Vec3 c=foot.add(0,-7+lift*10,0);
                g.ring(c,radius,.31,ICE,k*sin(PI*lift));
                for(int j=0;j<18;j++) {
                    double a=TURN*j/18+lift*1.85;
                    Vec3 p=c.add(polar(a,radius,0));
                    shard(c.add(polar(a-.26,radius-.9,-1.66)),p,.17,j%4==0?GOLD:ICE,k*sin(PI*lift));
                    if(j%3==1 && p.dot(g.look)>0) {
                        Vec3 n=polar(a,1,0);
                        double life=k*sin(PI*lift)*unit((p.length()-3)/5);
                        TowerMasonry.brick(m,p,UP.cross(n).scale(.38),UP.scale(.30),n.scale(.17),
                                j/3+i,ICE,life);
                    }
                }
            }
        }
        // Separate feather vanes leave two fans with a clear centre for the
        // model. Each inherits the outward pitch of the unfolding wing.
        for(int s=-1;s<=1;s+=2) for(int i=0;i<19;i++) {
            double a=i*.087-.45;
            double u=unit((t-12-i*.39)/16);
            double r=(3+u*u*(11+2*sin(i*1.6)))*ramp(t,2,16);
            Vec3 tip=at(back,s*cos(a)*r,sin(a)*r,-u*i*.19);
            Vec3 root=at(back,s*cos(a)*(r-2.34),sin(a)*(r-2.34),-u*i*.19);
            shard(root,tip,.27,i%3==0?shade:hue,k*ramp(t,8,18));
        }
        g.star(anchor,2.6,shade,k);
        if(t>20) {
            double v=(t-20)/20;
            g.ring(foot.add(0,1,0),2+32*v,.84,hue,k*(1-v));
            g.disc(back,6,hue,k*(1-v)*.55);
        }
    }
    private void fracture() {
        double u=ramp(t,0,23);
        Vec3 core=foot.add(0,2.36-.52*u,0);
        for(int i=0;i<12;i++) {
            double a=i*GOLDEN;
            Vec3 p=core;
            for(int j=1;j<=5;j++) {
                double d=(1.8+i%4*.38)*u*j/5;
                Vec3 q=core.add(polar(a+.093*cos(j*3+i),d,d*(.44+.75*sin(a*2.7))));
                g.beam(p,q,.14,j%2==0?WHITE:GOLD,opacity*u);
                p=q;
            }
        }
        g.disc(core,2.8,GOLD,u*opacity*.64);
    }
}
