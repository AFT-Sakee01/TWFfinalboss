package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Camera-relative impact geometry. No world queries, particle entities or per-impact state. */
final class GroundImpact {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int WHITE=0xfff5d1, COAL=0x211b2b, FIRE=0xff8035;

    private GroundImpact() {}

    private static double noise(long seed) {
        seed=(seed^(seed>>>30))*0xbf58476d1ce4e5b9L;
        seed=(seed^(seed>>>27))*0x94d049bb133111ebL;
        return ((seed^(seed>>>31))>>>11)*0x1.0p-53;
    }
    private static double sat(double x) { return max(0,min(1,x)); }
    private static int ink(int rgb,double opacity) { return ((int)(255*sat(opacity))<<24)|(rgb&0xffffff); }
    private static Vec3 radial(double a) { return new Vec3(cos(a),0,sin(a)); }

    /** age is measured from ground contact, in fractional client ticks. */
    static void draw(KnightClient.Mesh m,Radiance g,Vec3 from,Vec3 to,int rgb,double age,int duration) {
        if (age<0 || age>=duration || to.lengthSqr()>180*180) return;
        int tier=duration>=26?2:duration>=16?1:0;
        double scale=tier==2?1:tier==1?.71:.44;
        if (to.dot(g.look)<-9*scale) return;
        // Reconstruct the stationary world cell before seeding. Moving the camera must not
        // rearrange the debris. Quantise at 1/8 block to separate adjacent spear impacts.
        Vec3 world=to.add(g.eye);
        long seed=round(world.x*8)*73856093L ^ round(world.z*8)*19349663L
                ^ round(world.y*8)*83492791L ^ rgb;
        Vec3 incoming=to.subtract(from);
        double yaw=incoming.horizontalDistanceSqr()>.01?atan2(incoming.z,incoming.x):noise(seed)*2*PI;
        double bias=min(1,incoming.horizontalDistance()/max(.001,incoming.length())*1.5);
        double u=age/duration, fade=sat((1-u)*3.6);
        Vec3 floor=to.add(0,.022,0);
        double flash=pow(max(0,1-age/(2.1+scale*3.8)),2);
        if (flash>0) {
            Vec3 core=floor.add(0,.21*scale,0);
            g.star(core,scale*(1.26+.43*age),rgb,1.18*flash);
            g.pool(floor,scale*(2.7+.68*age),rgb,.81*flash);
            g.beam(core,core.add(0,scale*2.9*flash,0),scale*.68,WHITE,.88*flash);
        }
        int rays=tier==2?9:tier==1?5:2;
        for (int i=0;i<rays;i++) {
            long k=seed+101*i;
            Vec3 dir=radial(yaw+2*PI*(i+.42*noise(k+1))/rays);
            double reach=scale*(1.12+1.67*noise(k+2))*(1+.23*bias*cos(i*2*PI/rays));
            scar(m,g,floor,dir,reach,scale,rgb,age,u,fade,noise(k+3));
            if (u<.56) flame(m,g,floor,dir,age,u,scale,rgb,k);
        }
        int rocks=tier==2?23:tier==1?9:3;
        for (int i=0;i<rocks;i++) {
            long k=seed+i*313L+71;
            // A steep impact throws a broken crown. A skidding shot pushes its fan forward.
            double arc=i%4==3?PI:PI*(1-.68*bias);
            Vec3 d=radial(yaw+arc*(2*noise(k)-1));
            stone(m,g,floor,d,k,i,age,duration,scale,rgb,fade);
        }
        int plumes=tier==2?14:tier==1?6:2;
        for (int i=0;i<plumes;i++) {
            long k=seed+1777+i*127;
            Vec3 d=radial(yaw+2*PI*(i+noise(k))/plumes);
            double p=sat((u-noise(k+1)*.11)*1.17);
            if (p<=0 || p>=1) continue;
            double spread=1-pow(1-p,3);
            Vec3 ash=floor.add(d.scale(scale*(1.9+noise(k+2)*3.4)*spread))
                    .add(0,scale*(.1+.55*p+noise(k+3)*.36*spread),0);
            double opacity=sin(PI*p)*sat(ash.length()-.6);
            double r=scale*(.19+1.12*p);
            g.disc(ash,r*1.38,0xd0a68c,.17*opacity);
            if (tier>0 && opacity>.04) {
                Vec3 side=d.cross(UP).scale(r*.82);
                g.ribbon(ash.subtract(side),ash.add(side),g.up.scale(r*.44),0x918291,.12*opacity);
            }
        }
        // Scalding grit skips low across the surface, small enough to read between the rocks.
        int grit=tier==2?56:tier==1?23:7;
        for(int i=0;i<grit;i++) {
            long k=seed+6511+i*97;
            double p=(age-noise(k)*1.44)/(duration*(.27+.32*noise(k+1)));
            if(p<0 || p>=1) continue;
            double reach=(1.81+4.1*noise(k+2))*scale;
            Vec3 dir=radial(yaw+(i+.77*noise(k+3))*PI*2/grit);
            double lift=scale*(.17+1.39*noise(k+4));
            Vec3 pos=floor.add(dir.scale(reach*(.06+p*(1.68-.74*p)))).add(0,.06+4*lift*p*(1-p),0);
            if(pos.dot(g.look)<.35 || pos.length()<.84) continue;
            double life=(1-p*p)*sat(pos.length()-.62);
            Vec3 tip=pos.subtract(dir.scale(scale*(.11+.57*noise(k+6))*(1-p)))
                    .add(0,(2*p-1)*lift*.18,0);
            g.beam(pos,tip,.098*sqrt(scale),i%3==0?rgb:WHITE,life);
            if(i%3==0) g.star(pos,.144*sqrt(scale),rgb,life*.92);
            else {
                double size=scale*(.025+.058*noise(k+5))*(1-p*.73);
                m.box(pos.x,pos.y,pos.z,size,size*.83,size,ink(i%2==0?0xa7957a:rgb,life));
            }
        }
        int sparks=tier==2?36:tier==1?17:5;
        for (int i=0;i<sparks;i++) {
            long k=seed+3401+i*47;
            double t=age-noise(k)*duration*.32;
            double life=duration*(.27+.47*noise(k+1));
            if (t<0 || t>=life) continue;
            Vec3 dir=radial(yaw+(2*noise(k+2)-1)*PI*(1-.48*bias));
            double v=(.24+.56*noise(k+3))*sqrt(scale);
            double climb=(.21+.55*noise(k+4))*sqrt(scale);
            double slide=t/(1+.095*t), h=climb*slide-.007*t*t;
            if (h<0) continue;
            Vec3 ember=floor.add(dir.scale(v*slide)).add(0,h+.06,0);
            double hot=(1-t/life)*sat(ember.length()-.54);
            Vec3 tail=dir.scale(-v*.85/pow(1+.095*t,2)).add(0,-.08*scale-climb*.24+.014*t,0);
            g.beam(ember,ember.add(tail),.095*sqrt(scale),i%3==0?rgb:WHITE,hot);
        }
    }

    private static void scar(KnightClient.Mesh m,Radiance g,Vec3 c,Vec3 d,double length,
                             double scale,int rgb,double age,double u,double fade,double seed) {
        double dist=length*sat(.17+age*.31);
        Vec3 side=d.cross(UP);
        Vec3 split=c.add(d.scale(.46*dist)).add(side.scale((seed-.5)*.31*dist));
        Vec3 tip=c.add(d.scale(dist)), w=side.scale(.24*scale);
        m.quad(c.subtract(w),c.add(w),split.add(w.scale(.42)),split.subtract(w.scale(.42)),ink(COAL,.84*fade));
        m.quad(split.subtract(w.scale(.42)),split.add(w.scale(.42)),tip,tip,ink(COAL,.68*fade));
        double heat=pow(1-u,2);
        g.beam(c.add(0,.013,0),split.add(0,.013,0),.17*scale,rgb,heat);
        g.beam(split.add(0,.013,0),tip.add(0,.013,0),.088*scale,FIRE,.85*heat);
    }

    private static void flame(KnightClient.Mesh m,Radiance g,Vec3 c,Vec3 d,double age,
                              double u,double scale,int rgb,long seed) {
        double v=sat((u-noise(seed+4)*.085)*2.13);
        if (v<=0 || v>=1) return;
        double height=scale*(.7+noise(seed+5)*2.35)*sin(PI*sqrt(v))*(1-v*.51);
        Vec3 foot=c.add(d.scale(scale*(.24+v*.96)));
        Vec3 bend=foot.add(d.scale(height*.45)).add(0,height*.52,0);
        Vec3 top=bend.add(d.scale(height*.18)).add(0,height*.48,0)
                .add(d.cross(UP).scale(height*.16*sin(seed%77+age*.8)));
        Vec3 w=d.cross(UP).scale(height*.126);
        double power=sat(foot.length()-.56)*(1-v);
        if (power<=.01) return;
        m.quad(foot.subtract(w),foot.add(w),bend.add(w.scale(.5)),bend.subtract(w.scale(.5)),ink(FIRE,.69*power));
        m.quad(bend.subtract(w.scale(.5)),bend.add(w.scale(.5)),top,top,ink(rgb,.64*power));
        g.beam(foot,bend,height*.28,WHITE,.94*power);
        g.beam(bend,top,height*.17,rgb,.9*power);
    }

    private static void stone(KnightClient.Mesh m,Radiance g,Vec3 floor,Vec3 d,long seed,int index,
                              double age,int duration,double scale,int rgb,double fade) {
        int layer=index%3;
        double t=age-(layer==0?0:noise(seed+1)*duration*.1);
        if (t<0) return;
        // Analytic parabolas with two increasingly inelastic bounces. The same reduced
        // horizontal speed drives the spin, so a fragment stops moving when it settles.
        double flight=duration*(.32+.115*layer+.095*noise(seed+2));
        double second=flight*(.25+.1*noise(seed+3)), third=second*.28;
        double travel=min(t,flight)+.48*min(second,max(0,t-flight))+.16*min(third,max(0,t-flight-second));
        double local=t,span=flight;
        if (local>span) { local-=span; span=second; }
        if (local>span) { local-=span; span=third; }
        double height=.039*local*max(0,span-local);
        double speed=(.19+.19*noise(seed+4))*(1.24-layer*.21)*sqrt(scale);
        Vec3 foot=floor.add(d.scale(.12*scale+speed*travel));
        if (foot.dot(g.look)<-.6) return;
        double weight=fade*sat((foot.length()-.58)*1.85);
        if (weight<.01) return;
        // Spear showers only throw chips. The rider's landing and heavier blows lift
        // whole bricks from alternating trajectories across all three height bands.
        int stride=duration>=22?2:4;
        boolean brick=duration>=16 && index%stride==0;
        double grain=noise(seed+5);
        double half=scale*sqrt(fade)*(brick?.285+.125*grain:(.092+.145*grain)*(1.15-.13*layer));
        double roll=PI*(1+(int)(noise(seed+6)*3))*travel/(flight+.48*second+.16*third);
        Vec3 across=radial(noise(seed+7)*PI*2+travel*.16);
        Vec3 x=across.scale(cos(roll)*half).add(0,sin(roll)*half,0);
        Vec3 y=across.scale(-sin(roll)).add(0,cos(roll),0).scale(half*(brick?.52:.79));
        Vec3 z=across.cross(UP).scale(half*(brick?.56:.65+.58*noise(seed+8)));
        Vec3 p=foot.add(0,height+abs(x.y)+abs(y.y),0);
        if (p.lengthSqr()<.43) return;
        if (brick) {
            weight*=sat((p.length()-.86)*1.1);
            if (weight<.01) return;
            int rune=index%(2*stride)==0 && p.lengthSqr()<28*28 ? (int)(noise(seed+9)*4) : -1;
            TowerMasonry.brick(m,p,x,y,z,rune,rgb,weight);
        }
        double heat=weight*sat(1.05-t/flight);
        if (!brick) {
            Vec3 a=p.subtract(x).subtract(y).subtract(z), b=a.add(x.scale(2));
            Vec3 e=p.subtract(x).add(y).subtract(z), f=e.add(x.scale(2));
            Vec3 back=z.scale(2), c=b.add(back), h=e.add(back), j=f.add(back), l=a.add(back);
            m.quad(a,l,h,e,ink(0x46394a,weight));
            m.quad(b,f,j,c,ink(0x837081,weight));
            m.quad(a,e,f,b,ink(0x685969,weight));
            m.quad(l,c,j,h,ink(0x594957,weight));
            m.quad(a,b,c,l,ink(0x32283b,weight));
            m.quad(e,h,j,f,ink(0xa39393,weight));
            if (heat>.02) {
                Vec3 rim=f.lerp(j,.8), notch=e.lerp(f,.32);
                m.quad(notch.add(y.scale(.02)),f.add(y.scale(.02)),rim.add(y.scale(.02)),rim.add(y.scale(.02)),
                        ink(rgb,heat));
                g.beam(notch,rim,half*.88,WHITE,heat);
            }
        }
        if (t<flight && heat>.02) {
            Vec3 trail=d.scale(-speed*1.76).add(0,-.069*(flight-2*t),0);
            g.beam(p,p.add(trail),half*1.28,rgb,.69*heat);
            g.disc(p,half*2.9,rgb,heat*.48);
        }
        if (t>flight && t<flight+2) g.pool(foot,half*2.4,rgb,.37*weight*(1-(t-flight)*.5));
    }
}
