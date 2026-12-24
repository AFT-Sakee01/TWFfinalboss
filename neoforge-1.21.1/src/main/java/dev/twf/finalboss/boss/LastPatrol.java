package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarWatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.ArrayList;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The four riders share one clock. Each observer has a separate flight of missiles. */
final class LastPatrol {
    static final int COUNT=4;
    static final double SCALE=2.65;
    private static final int[] FIRE={36,95,157,216,272,334,392,422,453,481,512,542};
    private static final double HIT=1.12;
    private final Vec3 crown;
    private final ArrayList<Missile> flying=new ArrayList<>();
    private Vec3 velocity=Vec3.ZERO;

    LastPatrol(Vec3 crown) { this.crown=crown; }

    static Vec3 feet(Vec3 crown,int horse,double tick) {
        double t=max(0,tick), phase=horse*PI/2;
        double a=phase+.032*t+.012*max(0,t-400)+.09*sin(.056*t+phase);
        double r=55+4.8*sin(.053*t+horse*2.17);
        double y=30+5.9*sin(.078*t+horse*1.84);
        double u=min(1,t/26);
        double out=u*(2-u), lift=sin(PI*u);
        return crown.add(r*out*cos(a),(y+1.32)*out-1.32+6*lift*lift,r*out*sin(a));
    }

    static Vec3 heading(int horse,double tick) {
        return feet(Vec3.ZERO,horse,tick+.5).subtract(feet(Vec3.ZERO,horse,tick-.5)).normalize();
    }

    static Vec3 muzzle(Vec3 crown,int horse,double tick) {
        return feet(crown,horse,tick).add(0,1.32*SCALE,0).add(heading(horse,tick).scale(1.24*SCALE));
    }

    // Positive charge is blue. The whole patrol charges together, then the
    // rider with a clear approach for this particular pilot discharges.
    static double arming(double tick) {
        for(int i=0;i<FIRE.length;i++) {
            double left=FIRE[i]-tick;
            if(left>=0) return max(0,1-left/10)*((i&1)==0?-1:1);
        }
        return 0;
    }

    static int horse(int id) { return (id>>3)&3; }

    // Avoid a point-blank launch, and favour crossfire over a head-on shot
    // that would catch even a fast pilot flying along the orbit.
    private int rider(Vec3 target,int tick,int skip) {
        double best=Double.POSITIVE_INFINITY;
        int pick=0;
        for(int i=0;i<COUNT;i++) {
            if(i==skip) continue;
            Vec3 d=target.subtract(muzzle(crown,i,tick));
            double distance=d.length();
            if(distance<32) continue;
            double score=abs(distance-48)+88*abs(d.normalize().dot(velocity));
            if(score<best) { pick=i; best=score; }
        }
        return pick;
    }

    private void launch(int tick,int horse,Vec3 target,boolean blue,StarVolley group) {
        boolean hard=tick>=400;
        Vec3 origin=muzzle(crown,horse,tick), d=target.subtract(origin);
        // Time of flight grows with distance. Cap it for pilots in distant
        // keeps, so even the last salvo passes its target before the bell.
        int travel=min(hard?38:52,max(hard?15:18,(int)ceil(d.length()/(hard?2.8:2.35))));
        int key=(tick<<5)|(horse<<3);
        if(!blue) {
            // Pitch up out of the saddle, then turn toward the moving pilot.
            Vec3 v=d.add(0,5,0).normalize().scale(d.length()/travel);
            flying.add(new Missile(origin,v,key,travel,false,group));
            return;
        }
        // Aim once. Cut across the predicted path at several different heights
        // and arrival times, leaving room to dive or turn back through the gaps.
        Vec3 lead=velocity.scale(min(1,(hard?.76:.69)/max(.001,velocity.length())));
        Vec3 axis=d.normalize(), side=Starfall.tangent(axis), up=axis.cross(side);
        int count=hard?5:3;
        for(int j=0;j<count;j++) {
            double a=j*2.39996323+tick*.133;
            double offset=j==0?0:1.85+.68*j;
            Vec3 wing=side.scale(cos(a)*offset).add(up.scale(sin(a)*offset));
            int arrival=travel+(j%2==0?j:-j);
            Vec3 v=d.add(wing).scale(1./arrival).add(lead);
            flying.add(new Missile(origin,v,key|j,arrival,true,group));
        }
    }

    private static final class Missile {
        final int id, travel;
        final boolean blue;
        Vec3 position, v;
        boolean coasting;

        final StarVolley group;
        Missile(Vec3 origin,Vec3 velocity,int id,int travel,boolean blue,StarVolley group) {
            this.group=group;
            group.attach();
            position=origin;
            v=velocity;
            this.id=id;
            this.travel=travel;
            this.blue=blue;
        }

        void guide(Vec3 target,int age) {
            if(blue || coasting) return;
            Vec3 d=target.subtract(position);
            double speed=v.length();
            boolean hard=(id>>5)>=400;
            int coast=hard?7:9;
            // The colour change is final. A dodge after this moment cannot
            // bend the rocket back, even if the pilot crosses behind it.
            if(age>travel-coast || d.lengthSqr()<=speed*speed*coast*coast) {
                coasting=true;
                return;
            }
            Vec3 aim=d.normalize(), forward=v.normalize();
            double limit=hard?.094:.078, dot=aim.dot(forward);
            if(dot>=cos(limit)) v=aim.scale(speed);
            else {
                Vec3 side=aim.subtract(forward.scale(dot));
                if(side.lengthSqr()<1e-10) side=Starfall.tangent(forward);
                v=forward.scale(speed*cos(limit)).add(side.normalize().scale(speed*sin(limit)));
            }
        }
    }

    int step(Fx fx,Vec3 before,Vec3 now,int tick,StarWatch watch) {
        return advance(fx::shape,before,now,tick,watch);
    }

    interface Trail { void emit(Fx.Kind kind,Vec3 a,Vec3 b,int id,double age); }

    int advance(Trail trail,Vec3 before,Vec3 now,int tick) {
        return advance(trail,before,now,tick,null);
    }
    private int advance(Trail trail,Vec3 before,Vec3 now,int tick,StarWatch watch) {
        if(tick<0 || tick>=LastSky.END) return 0;
        Vec3 motion=now.subtract(before);
        velocity=motion.lengthSqr()>4?Vec3.ZERO:velocity.lerp(motion,.52);
        for(int i=0;i<FIRE.length;i++) if(tick==FIRE[i]) {
            int horse=rider(now,tick,-1);
            boolean blue=(i&1)!=0;
            var group=new StarVolley();
            launch(tick,horse,now,blue,group);
            if(!blue && tick>=400) launch(tick,rider(now,tick,horse),now,false,group);
        }
        boolean hit=false;
        for(var it=flying.iterator();it.hasNext();) {
            Missile m=it.next();
            int age=tick-(m.id>>5)+1;
            m.guide(now,age);
            Vec3 a=m.position;
            m.position=a.add(m.v);
            trail.emit(m.blue?Fx.Kind.PATROL_BLUE:Fx.Kind.PATROL_SEEKER,
                    a,m.position,m.id,m.coasting?-age:age);
            if(AerialCast.crosses(before,now,a,m.position,HIT)) {
                hit=true;
                if(watch!=null) watch.hit(m.group);
                m.group.release();
                it.remove();
            } else {
                int left=min(m.travel+15-age,LastSky.END-tick-1);
                if(watch!=null) {
                    watch.sphere(m.group,m.id,before,now,a,m.position,HIT);
                    watch.line(m.position,m.v,now,HIT,left,null);
                }
                if(left<=0) { m.group.release(); it.remove(); }
            }
        }
        return hit?(tick>=400?18:14):0;
    }
}
