package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Distant, additive echoes of a real impact or celestial projection. All inputs are world space. */
final class CastleResonance {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int ICE=0x62cfff, PEARL=0xd6faff, AMBER=0xff9842;
    private final Radiance g;
    private final Fx.Scene scene;
    private final Vec3 origin;
    private final double reach, sky;

    private CastleResonance(Radiance g,Fx.Scene scene,Vec3 origin) {
        this.g=g;
        this.scene=scene;
        this.origin=origin;
        double extent=36, top=origin.y;
        for (int i=0;i<scene.sites().size();i++) {
            Vec3 site=scene.sites().get(i);
            double r=i==0?scene.radius():5.5;
            extent=max(extent,site.subtract(origin).horizontalDistance()+sqrt(2)*r);
            top=max(top,site.y);
        }
        reach=extent+5;
        sky=max(22,top-origin.y+16);
    }

    static void draw(KnightClient.Mesh m,Radiance g,Fx.Scene scene,Fx.Path shot,double age,float time) {
        if (scene==null || scene.radius()<=0 || scene.sites().isEmpty() || age<0 || age>=shot.duration()) return;
        boolean crash=shot.kind()==Fx.Cue.CRASH && shot.duration()>=32;
        boolean moon=shot.kind()==Fx.Cue.LUNAR;
        if (!crash && !moon && shot.kind()!=Fx.Cue.SOLAR) return;
        Vec3 delta=shot.to().subtract(scene.sites().get(0));
        // Only the main emitter owns the sky. The side decks retain their own local discs.
        if (max(abs(delta.x),abs(delta.z))>scene.radius()+.25 || abs(delta.y)>8
                || shot.to().distanceToSqr(g.eye)>145*145) return;
        var effect=new CastleResonance(g,scene,shot.to());
        if (crash) effect.wake(shot,age/shot.duration());
        else if (age>=8) effect.corona(shot,moon,age-8,time);
    }

    private static double smooth(double x) {
        x=max(0,min(1,x));
        return x*x*(3-2*x);
    }
    private static Vec3 radial(double angle) { return new Vec3(cos(angle),0,sin(angle)); }

    // Cull whole sections, including their soft edges, against every deck (even the lower one).
    private boolean clear(Vec3 a,Vec3 b,double pad) {
        for (int i=0;i<scene.sites().size();i++) {
            Vec3 p=scene.sites().get(i);
            if (max(a.y,b.y)+pad<p.y-1 || min(a.y,b.y)-pad>p.y+7) continue;
            double r=(i==0?scene.radius():5.5)+pad+1.5;
            if (min(a.x,b.x)<=p.x+r && max(a.x,b.x)>=p.x-r
                    && min(a.z,b.z)<=p.z+r && max(a.z,b.z)>=p.z-r) return false;
        }
        return true;
    }

    private void ribbon(Vec3 a,Vec3 b,Vec3 edge,int rgb,double light) {
        if (light<.005 || !clear(a,b,edge.length())) return;
        Vec3 x=a.subtract(g.eye), y=b.subtract(g.eye);
        double near=smooth((min(x.length(),y.length())-7)/12);
        if (near<=0) return;
        g.stroke(x,y,edge,edge,rgb,rgb,light*near,light*near);
    }

    private void wake(Fx.Path shot,double u) {
        // The gold cooperative finale and the enhanced plunge share a lifetime. The former's
        // last step is 1.32 blocks, whereas the plunge accelerates from an 18-block dive.
        boolean finale=shot.duration()==34 || shot.duration()==36 && shot.from().y-origin.y<2;
        boolean cross=shot.duration()==36 && !finale;
        int tint=finale?ICE:shot.color();
        double power=smooth(u/.12)*smooth((1-u)/.26);
        double radius=reach*(u/.58);
        Vec3 base=origin.add(0,-3.35,0);
        // The low pressure front crosses the castle below its floors. The four longer
        // branches of the enhanced attack preserve its actual east/west and north/south axes.
        Vec3 last=null;
        for (int i=0;i<=48;i++) {
            double a=i*PI/24, lobe=cross?pow(abs(cos(2*a)),12):0;
            Vec3 p=base.add(radial(a).scale(radius*(1+.18*lobe)))
                    .add(0,.28*sin(a*8-u*11),0);
            if (last!=null) ribbon(last,p,UP.scale(1.28+.55*lobe),tint,power*(.29+.15*lobe));
            last=p;
        }
        if (cross) for (int i=0;i<4;i++) {
            Vec3 d=radial(i*PI/2);
            ribbon(base.add(d.scale(radius*.69)),base.add(d.scale(radius*1.18)),UP.scale(.91),
                    0xffedb2,power*.48);
        }
        // The leading edge kicks up a crown of splinters. Vary the height and delay along
        // the rim, with the four highest spires aligned to the real cross-shaped strike.
        for(int i=0;i<40;i++) {
            double a=i*PI/20;
            double axis=cross?pow(abs(cos(2*a)),12):0;
            double launch=.58/(1+.18*axis)+.036*abs(sin(i*72.341));
            double p=(u-launch)/(1-launch);
            if(p<=0 || p>=1) continue;
            Vec3 d=radial(a),side=d.cross(UP);
            Vec3 root=base.add(d.scale(reach));
            double h=(sky+8)*(.3+.22*cos(i*35.57)+.36*(i%2)+.72*axis);
            Vec3 tip=root.add(d.scale(16*p)).add(0,3+(h+4)*sin(1.81*p),0)
                    .add(side.scale(sin(i*13.8)*p*6));
            double shine=smooth(p/.15)*smooth((1-p)/.47);
            int edge=finale?PEARL:0xffe297;
            Vec3 bottom=root.lerp(tip,.32*p);
            Vec3 vein=bottom.lerp(tip,.58).add(side.scale(1.3*sin(i*173)));
            if(!clear(root,tip,2.4)) continue;
            Vec3 point=tip.subtract(g.eye);
            if(point.dot(g.look)<-4 || point.length()<10) continue;
            double v=shine*smooth((point.length()-10)/12);
            Vec3 v1=bottom.subtract(g.eye), v2=vein.subtract(g.eye);
            g.stroke(v1,v2,side.scale(2.1),side.scale(1.18),tint,tint,v*.38,v*.92);
            g.stroke(v2,point,side.scale(1.18),Vec3.ZERO,tint,edge,v*.92,v*.57);
            g.beam(v2,point,.44,edge,v*.79);
            g.disc(point,1.95,tint,v*.9);
            if(i%2==1) g.star(point,1.27,edge,v*.76);
            if(p<.53) g.disc(root.subtract(g.eye),5.3,tint,(1-p/.53)*v);
        }
        // The crest turns upward only beyond the furthest possible corner of every roof.
        for (int i=0;i<8;i++) {
            boolean cardinal=i<4;
            if (cross && !cardinal) continue;
            double a=(cardinal?i:i-4+.5)*PI/2;
            if (!cardinal && scene.sites().size()>i-3) {
                Vec3 toward=scene.sites().get(i-3).subtract(origin);
                a=atan2(toward.z,toward.x);
            }
            double start=cross?.58/1.18:.58;
            double p=(u-start)/(1-start);
            if (p<=0) continue;
            Vec3 d=radial(a), side=d.cross(UP);
            Vec3 foot=base.add(d.scale(reach)), prev=foot;
            double rise=(sky+12)*(cross?1.22:cardinal?.72:1.05);
            for (int j=1;j<=7;j++) {
                double s=p*j/7;
                Vec3 next=foot.add(d.scale(18*s+8*s*s)).add(0,rise*sin(s*1.45),0)
                        .add(side.scale((i%2==0?1:-1)*s*s*6));
                double hot=power*smooth(p/.13)*(.37+.58*j/7.);
                ribbon(prev,next,side.scale((cross?2.6:1.9)*(1-.56*s)),tint,hot);
                if (j>4) ribbon(prev,next,side.scale(.28),finale?PEARL:0xffefb3,hot*.85);
                prev=next;
            }
        }
    }

    private void corona(Fx.Path shot,boolean moon,double age,float time) {
        double life=shot.duration()-8;
        if (life<=0) return;
        double growth=smooth(age/min(29,life*.64)), fade=smooth(age/6)*smooth((life-age)/12);
        int color=moon?0x92baff:shot.color();
        Vec3 outward=moon?new Vec3(1,0,0):new Vec3(0,0,-1);
        Vec3 axis=outward.cross(UP);
        // Two continuous arms originate on the actual projected body. The sun curls
        // back into prominences, while the moon sweeps a long, inclined sickle.
        for (int sign=-1;sign<=1;sign+=2) {
            Vec3 prev=origin;
            for (int i=1;i<=32;i++) {
                double p=growth*i/32, wave=sin(PI*p), pulse=.5+.5*cos(p*19-age*.34);
                double along=moon?reach*sin(1.84*p):reach*(p+.19*sin(2*PI*p));
                double depth=moon?reach*(.5-.5*cos(PI*p)):reach*(.37*wave+.14*p);
                double height=moon?sky*(1.14*wave+.6*p)+sign*9*p:
                        sky*(.78*wave+.52*p)+12*sin(PI*p*3)*wave;
                height+=wave*1.25*sin(p*12+time*.079);
                Vec3 next=origin.add(axis.scale(sign*along)).add(outward.scale(depth)).add(0,height,0);
                double energy=fade*smooth(p/.13)*smooth((1-p)/.20)*(.44+.23*pulse);
                Vec3 edge=UP.scale(.9+wave*2.18);
                ribbon(prev,next,edge,color,energy);
                ribbon(prev,next,UP.scale(.29),moon?PEARL:0xffefae,energy*.81);
                if(i%2==0 && energy>.04 && clear(next,next,1.1)) {
                    Vec3 dot=next.subtract(g.eye);
                    double light=energy*smooth((dot.length()-9)/12);
                    g.star(dot,.34+1.1*pow(pulse,4),moon?PEARL:0xffdf86,light);
                    Vec3 ember=dot.add(0,sign*1.9*wave*cos(12*p+time*.13),0);
                    g.beam(dot,ember,.165,color,light*.72);
                    g.disc(ember,.49,color,light);
                }
                if (i%3==0) {
                    Vec3 flare=next.add(outward.scale(1.7+4*wave)).add(0,moon?-3*wave:wave*(5+7*pulse),0);
                    ribbon(next,flare,axis.scale(.73),moon?ICE:AMBER,energy*.67);
                }
                prev=next;
            }
        }
    }
}
