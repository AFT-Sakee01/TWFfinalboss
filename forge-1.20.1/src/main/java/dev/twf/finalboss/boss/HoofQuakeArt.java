package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The advancing stone lip is the damaging front. Loose chips rise behind it and fall in place. */
final class HoofQuakeArt {
    private static final int CORE=0xfff6ca, AMBER=0xffab3e, LAVA=0xff5427, IRIS=0x8350ec;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int STEPS=64;
    private static final Vec3[] DIR=new Vec3[STEPS+1];
    static {
        for(int i=0;i<STEPS;i++) {
            double a=i*2*PI/STEPS;
            DIR[i]=new Vec3(cos(a),0,sin(a));
        }
        DIR[STEPS]=DIR[0];
    }
    private HoofQuakeArt() {}
    private static int ink(int color,double power) {
        return (int)(255*min(1,max(0,power)))<<24 | color;
    }

    static void draw(KnightClient.Mesh m,Radiance glow,Fx.Shape s,Vec3 a,float time,double alpha) {
        int r=s.color()&255, fork=s.color()>>>8, tick=(int)s.width(), life=HoofQuake.life(r);
        if(tick<0 || tick>life || alpha<=0 || a.lengthSqr()>112*112) return;
        double part=time-floor(time), age=tick+part;
        double radius=HoofQuake.front(r,tick)*(1-part)+HoofQuake.front(r,tick+1)*part;
        double extent=fork!=0?max(radius,HoofQuake.TIP):radius;
        if(a.dot(glow.look)<-extent-1 || radius<.03) return;
        double load=min(1,age/HoofQuake.LOAD);
        double light=alpha*min(1,life+1-age);
        Vec3 base=a.add(0,.033,0);
        if(fork!=0) fissures(m,glow,base,fork,age,light);
        if(age<HoofQuake.LOAD+2) {
            double flash=light*max(0,1-abs(age-HoofQuake.LOAD)*.45);
            glow.pool(base,radius+.52,AMBER,.83*flash);
            glow.star(base.add(0,.2,0),.73,CORE,flash);
        }
        // The rim rolls up into a ragged, orange-white breaking edge. Keep every solid
        // crest below jump clearance. A low violet wake makes it readable against pale stone.
        boolean far=a.lengthSqr()>42*42;
        int step=far || radius<3?2:1;
        double inner=max(.01,radius-1.15*load), outer=radius+.22*load;
        double height=.096+.218*load;
        Vec3 last=null, previousToe=null, previousTail=null;
        for(int i=0;i<=STEPS;i+=step) {
            Vec3 dir=DIR[i];
            double tooth=.062*cos(i*PI*.625-age*.77)+.037*cos(i*PI*.375+age*.84);
            Vec3 crest=base.add(dir.scale(radius)).add(0,height+load*tooth,0);
            Vec3 toe=base.add(dir.scale(outer)), tail=base.add(dir.scale(inner));
            if(last!=null && (last.dot(glow.look)>-.3 || crest.dot(glow.look)>-.3)) {
                Vec3 prev=DIR[i-step];
                int color=(i/step)%4==0?AMBER:LAVA;
                m.quad(previousToe,toe,crest,last,ink(color,.87*light));
                m.quad(last,crest,tail,previousTail,ink((i/step)%3==1?0x793255:0x352549,.77*light));
                glow.stroke(last,crest,prev.scale(.32),dir.scale(.32),CORE,CORE,light,light);
                glow.stroke(last,crest,UP.scale(.37*load),UP.scale(.37*load),AMBER,AMBER,.79*light,.79*light);
                glow.stroke(previousToe,toe,prev.scale(.66),dir.scale(.66),LAVA,LAVA,.64*light,.64*light);
                if(!far) {
                    glow.stroke(previousTail,tail,prev.scale(.51),dir.scale(.51),IRIS,IRIS,.49*light,.49*light);
                    if(i%3==0) glow.beam(crest,tail,.077,AMBER,.74*light);
                }
            }
            last=crest;
            previousToe=toe;
            previousTail=tail;
        }
        if(!far && age>HoofQuake.LOAD) eject(m,glow,base,r,age,light);
    }

    // Two seams spread from the impact before they vent. The gap between them stays clear.
    private static void fissures(KnightClient.Mesh m,Radiance g,Vec3 base,int fork,double age,double light) {
        double delay=age-HoofQuake.SPLIT;
        double reach=min(HoofQuake.TIP,age*1.15);
        double heat=min(1,age/HoofQuake.SPLIT), flash=delay<0?0:exp(-delay*.61);
        double lift=delay<0?0:min(1,max(0,HoofQuake.CLOSE-age));
        double fade=light*min(1,max(0,(HoofQuake.CLOSE+2-age)*.5));
        if(fade<.01) return;
        for(int sign=-1;sign<=1;sign+=2) {
            Vec3 axis=HoofQuake.branch(fork,sign), side=axis.cross(UP);
            Vec3 last=base;
            Vec3 rim=side.scale(HoofQuake.WIDTH);
            for(int i=0;i<=8;i++) {
                double d=HoofQuake.ROOT+i*(HoofQuake.TIP-HoofQuake.ROOT)/8;
                double tooth=sin(i*2.4+sign)*.106;
                Vec3 point=base.add(axis.scale(min(d,reach))).add(side.scale(tooth));
                double power=fade*(i==0?.42:1);
                Vec3 edge=side.scale(.133+.104*heat);
                m.quad(last.add(edge),point.add(edge),point.subtract(edge),last.subtract(edge),ink(0x431837,power));
                g.stroke(last,point,rim,rim,LAVA,AMBER,power*(.77+heat),power);
                g.beam(last,point,.083+.072*heat,CORE,power);
                if(i>0 && lift>0) {
                    Vec3 mid=last.lerp(point,.5);
                    Vec3 tip=mid.add(axis.scale(.19)).add(0,(.305+.087*cos(i*4.1))*lift,0);
                    m.quad(mid.subtract(rim),point,tip,tip,ink(AMBER,power));
                    m.quad(mid.add(rim),last,tip,tip,ink(LAVA,power));
                    g.beam(mid,tip,.37,CORE,fade*(.8+flash));
                    g.stroke(last,point,UP.scale(.77),UP.scale(.77),AMBER,AMBER,flash*fade,flash*fade);
                }
                if(reach<=d) {
                    g.star(point,.35+.45*heat+flash,AMBER,fade);
                    break;
                }
                last=point;
            }
        }
    }

    private static void eject(KnightClient.Mesh m,Radiance g,Vec3 base,int r,double age,double light) {
        // Stagger sixteen short ballistic arcs. Their roots use the wave radius when that
        // piece of floor was lifted, so the fragments never surf the front or follow the eye.
        for(int i=0;i<16;i++) {
            int born=(int)floor(age)-Math.floorMod((int)age-i*3,5);
            if(born<HoofQuake.LOAD) continue;
            double t=age-born, u=t/5, lift=4*u*(1-u);
            Vec3 dir=DIR[(i*4+born/5)%STEPS];
            Vec3 root=base.add(dir.scale(HoofQuake.front(r,born)-.24));
            Vec3 point=root.add(dir.scale(t*.18)).add(0,.07+(.31+.14*(i%3))*lift,0);
            if(point.dot(g.look)<.25 || lift<.01) continue;
            double size=(.09+.042*(i%3))*lift;
            Vec3 axis=dir.scale(cos(t*1.65)).add(0,sin(t*1.65),0);
            if(i%3==1) {
                // A few unmarked courses tip outward behind the orange damage cue.
                double alpha=light*min(1,max(0,point.length()-.76));
                if(alpha<.01) continue;
                Vec3 tangent=UP.cross(dir);
                TowerMasonry.brick(m,point,tangent.scale(size*1.68),axis.cross(tangent).scale(size*.84),
                        axis.scale(size*.72),-1,AMBER,alpha);
            } else {
                Vec3 edge=dir.cross(UP).scale(size*.54);
                Vec3 top=point.add(axis.scale(size)), bottom=point.subtract(axis.scale(size));
                m.quad(top,point.add(edge),bottom,point.subtract(edge),ink(0x37203f,light));
                g.beam(top,point.add(edge),.113,AMBER,light*lift);
            }
            Vec3 ember=point.add(0,.085,0);
            g.beam(ember,ember.add(dir.scale(-.16)).add(0,.36*(2*u-1),0),.079,CORE,light*lift);
        }
    }
}
