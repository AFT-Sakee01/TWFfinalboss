package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Secondary silhouettes derived entirely from the outermost live paths. No independent timers. */
final class CastleFlanks {
    private static final Vec3 X=new Vec3(1,0,0), Y=new Vec3(0,1,0), Z=new Vec3(0,0,1);
    private static final int ICE=0x90edff, LILAC=0x966aff, PALE=0xfff7e4;
    private static final int[] BOTH={-1,1};
    private CastleFlanks() {}

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Fx.Path shot,double age,float time) {
        if(scene==null || scene.sites().isEmpty() || scene.radius()<1 || age<0) return;
        Vec3 center=scene.sites().get(0);
        if(shot.kind()==Fx.Cue.HORSE && shot.duration()>1) {
            Vec3 path=shot.to().subtract(shot.from());
            Vec3 front=path.multiply(1,0,1).normalize();
            if(front.lengthSqr()<.1) return;
            double radius=scene.radius();
            boolean low=shot.duration()==PatternGeometry.wallDuration(true,scene.radius());
            // Only the two horses in the outer half-segments emit companions.
            double lane=shot.from().x-center.x;
            double outside=radius-.5*(radius/ceil(radius/5.)-2);
            for(int s:BOTH) {
                if(low && abs(lane*s-outside)>.04) continue;
                Vec3 side=low?X.scale(s):front.cross(Y).scale(s);
                herd(m,g,scene,shot,age,time,front,side,low);
            }
        }
    }

    private static double sat(double v) { return min(1,max(0,v)); }
    private static double smooth(double v) { v=sat(v);return v*v*(3-2*v); }
    private static int ink(int c,double a) { return (int)(sat(a)*255)<<24 | (c&0xffffff); }

    // Keep a full five-block vertical buffer over every playable floor, including unoccupied relays.
    static double clear(Fx.Scene scene,Vec3 p,double margin) {
        double visible=1;
        for(int i=0;i<scene.sites().size();i++) {
            Vec3 site=scene.sites().get(i);
            double y=p.y-site.y;
            double across=max(abs(p.x-site.x),abs(p.z-site.z))-(i==0?scene.radius():5);
            visible=min(visible,max(smooth((y-5)/3.),smooth((across-margin)/(i==0?1.15:3.5))));
        }
        return visible;
    }

    static double visibility(Radiance g,Vec3 p) {
        double distance=p.length();
        if(distance<7 || distance>136 || p.dot(g.look)<-4) return 0;
        double view=p.dot(g.look)/distance;
        return smooth((distance-7)/7.)*(1-.85*smooth((view-.943)/.053));
    }

    static void volley(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Fx.Path shot,double t,float time) {
        if(t>=SpearFlight.END) return;
        for(int sign:BOTH) {
            var wing=SpearFlight.wing(scene,shot,sign);
            if(wing!=null) sweep(m,g,wing,shot.color(),t,time);
        }
    }

    private static void sweep(KnightClient.Mesh m,Radiance g,SpearFlight.Wing wing,int color,double age,float time) {
        Vec3 side=wing.side(), front=wing.front();
        boolean full=KnightVisuals.CASTLE.get();
        for(int i=0;i<SpearFlight.WINGS;i++) {
            double f=i/(SpearFlight.WINGS-1.),start=SpearFlight.wingDelay(i);
            double show=smooth((2*age+6-2*start)/3.2);
            if(show<=0) continue;
            Vec3 world=wing.tip(i,age);
            Vec3 p=world.subtract(g.eye);
            if(p.dot(g.look)<-8) continue;
            // The heads are damaging, so never hide nearby weapons or cull them at the crosshair.
            double light=show*SpearFlight.fade(age)*(.57+.19*visibility(g,p));
            if(light<.012) continue;
            Vec3 axis=front.add(0,-.19,0).normalize();
            double len=3.61+.69*cos(i*2.5);
            Vec3 tail=world.subtract(axis.scale(len));
            double wake=full?min(3.8+3.2*f,world.subtract(wing.edge()).dot(front)):0;
            Vec3 base=tail.subtract(g.eye),neck=p.subtract(axis.scale(1.25)),blade=side.scale(.236);
            Vec3 rib=neck.add(0,.139,0),foot=neck.subtract(axis.scale(.48));
            m.quad(p,neck.add(blade),foot,rib,ink(color,light*1.23));
            m.quad(p,rib,foot,neck.subtract(blade),ink(PALE,light));
            m.beam(foot,base,.119,ink(color,light));
            g.beam(p,rib,.251,color,light);
            g.beam(rib,base,.149,color,light*.89);
            g.disc(neck,.74,color,light*.91);
            if(wake>.08) {
                Vec3 mid=base.subtract(front.scale(.46*wake)).add(0,.18*sin(i+time*.31),0);
                Vec3 end=base.subtract(front.scale(wake)).add(0,.42,0);
                g.stroke(base,mid,Y.scale(.222),Y.scale(.121),PALE,color,light,light*.55);
                g.stroke(mid,end,Y.scale(.121),Vec3.ZERO,color,color,light*.55,0);
            }
            if(full && age>SpearFlight.BREAK) {
                double u=(age-SpearFlight.BREAK)/(SpearFlight.END-SpearFlight.BREAK);
                Vec3 ember=base.add(side.scale(u*sin(4*i)*2)).add(0,2*u*cos(i),0);
                g.beam(ember,ember.subtract(front.scale(2.1*u)),.16,color,light);
            }
        }
    }

    private static void herd(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Fx.Path shot,double age,
                             float time,Vec3 front,Vec3 side,boolean low) {
        int ttl=shot.duration();
        Vec3 path=shot.to().subtract(shot.from());
        for(int rank=0;rank<4;rank++) {
            double local=age-rank*min(2.7,ttl*.075);
            if(local<=0 || local>ttl+9) continue;
            double fan=smooth(local/min(14,ttl*.57));
            double lead=local/ttl;
            double spread=(low?4.7:scene.radius()*.62+3.6)+rank*4.63;
            double height=(6.91+rank*1.66)*fan+.31*sin(time*.46+rank*2.1);
            Vec3 run=path.scale(lead).add(side.scale(spread*fan));
            Vec3 world=shot.from().add(run).add(0,height,0);
            Vec3 p=world.subtract(g.eye);
            double light=(.78-.048*rank)*fan*(1-smooth((local-ttl)/8))*visibility(g,p);
            if(light<.018) continue;
            Vec3 dir=front.add(side.scale((1-fan)*.74)).normalize();
            light*=min(clear(scene,world,2.6),clear(scene,world.subtract(dir.scale(4.3)),2.6));
            if(light<.018) continue;
            double phase=time*.591+rank*1.7;
            int hue=rank%2==0?shot.color():LILAC;
            // Tie each apparition to its stride, including the curve as it leaves the pack.
            Vec3 last=p.add(0,1.18,0);
            for(int j=1;j<=10;j++) {
                double u=j/10., past=max(0,local-u*min(8,ttl*.68));
                double then=smooth(past/min(14,ttl*.57));
                Vec3 step=shot.from().add(path.scale(past/ttl)).add(side.scale(spread*then))
                        .add(0,1.18+(6.91+rank*1.66)*then+.21*sin(phase-j*.55),0);
                double opacity=light*(1-u*.86)*clear(scene,step,2.6);
                if(opacity<.012) break;
                Vec3 q=step.subtract(g.eye);
                g.stroke(last,q,Y.scale(.58*(1.1-u)),Y.scale(.58*(1-u)),hue,LILAC,opacity,opacity*.86);
                g.beam(last,q,.27,hue,.81*opacity);
                if(j%2==1) g.star(q.add(0,.48*sin(phase+j),0),.37,ICE,opacity);
                last=q;
            }
            phantom(m,g,p,dir,phase,hue,light);
        }
    }

    // Low-detail side profile. The neck, jaw and four jointed legs use tapered facets.
    private static void phantom(KnightClient.Mesh m,Radiance g,Vec3 p,Vec3 f,double phase,int rgb,double alpha) {
        Vec3 side=f.cross(Y);
        Vec3 base=p.add(0,1.31,0),rump=base.subtract(f.scale(1.13)),chest=base.add(f.scale(.72));
        Vec3 poll=chest.add(f.scale(.682)).add(0,.86,0);
        Vec3 nose=poll.add(f.scale(.709)).add(0,-.391,0);
        int core=ink(ICE,alpha),body=ink(rgb,alpha*.96);
        m.beam(rump,chest,.81,body);
        m.beam(chest,poll,.51,body);
        m.beam(poll,nose,.346,core);
        g.disc(base,1.96,rgb,.49*alpha);
        g.beam(chest,poll,.42,rgb,alpha*.73);
        for(int s:BOTH) {
            Vec3 offset=side.scale(s*.32),ear=poll.add(offset.scale(.46));
            Vec3 a=rump.add(offset),b=chest.add(offset);
            m.quad(a.add(0,.38,0),b.add(0,.41,0),b.add(0,-.362,0),a.add(0,-.29,0),body);
            Vec3 crest=ear.subtract(f.scale(.36)).add(0,.425,0);
            m.quad(ear,ear.add(f.scale(.18)),crest,crest,core);
            g.beam(ear,crest,.129,ICE,alpha);
            for(int end:BOTH) {
                double reach=.5+.5*cos(phase+s*.93+end*.3);
                Vec3 root=(end>0?b:a).add(0,-.114,0);
                Vec3 joint=root.add(f.scale(end*(.19+.55*reach))).add(0,-.63+.39*reach,0);
                Vec3 hoof=joint.add(f.scale(end*(reach*.94-.39))).add(0,-.48+.24*reach,0);
                m.beam(root,joint,.247,body);
                m.beam(joint,hoof,.157,core);
                g.stroke(hoof,hoof.subtract(f.scale(.84)),Y.scale(.161),Vec3.ZERO,ICE,rgb,alpha,0);
            }
        }
        for(int j=0;j<4;j++) {
            Vec3 root=j<2?poll.add(0,.091,0):rump;
            Vec3 middle=root.subtract(f.scale(1.57)).add(0,.28*sin(phase*.74+j*2),0);
            Vec3 tail=root.subtract(f.scale(3.45+j*.31)).add(0,.51*cos(phase*.6+j*2),0);
            g.stroke(root,middle,Y.scale(.377),Y.scale(.23),ICE,rgb,alpha,alpha*.56);
            g.stroke(middle,tail,Y.scale(.23),Vec3.ZERO,rgb,LILAC,alpha*.56,0);
        }
    }
}
