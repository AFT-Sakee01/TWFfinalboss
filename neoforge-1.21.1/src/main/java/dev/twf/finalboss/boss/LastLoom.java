package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Knots orbit the rider's chest. Each launch sends one discharge down
 * either a crossing chord or an outward arch, never the entire web. */
final class LastLoom {
    static final int NODES=8, START=48, FIRST=80, STEPS=20;
    static final double HIT=.88;
    private LastLoom() {}

    static int kind(int index) { return index%3; }

    static Vec3 node(int index,double tick) {
        double s=index*2.39996323;
        double t=tick+.53*max(0,tick-400);
        double az=index*PI/4+.13*sin(s)+.008*t+.096*sin(.027*t+s);
        double r=31+5.6*cos(.023*t+s)+2.5*sin(.041*t+2*s);
        double y=23.5+6.8*sin(.036*t+s)+1.46*cos(.057*t-s);
        return new Vec3(r*cos(az),y,r*sin(az));
    }

    // Visit every third knot around the crown, so consecutive flashes
    // jump to the opposite side. Keep pre-eclipse arcs travelling at 400.
    private static int launch(int index,int wave) {
        int slot=index*3%NODES;
        return wave<8?FIRST+40*wave+5*slot:400+24*(wave-8)+3*slot;
    }
    private static int wave(int index,int tick) {
        int first=launch(index,0), total=launch(index,8);
        if(tick<first) return -1;
        return tick<total?(tick-first)/40:8+(tick-total)/24;
    }
    static boolean fire(int index,int tick) {
        return tick>=FIRST && tick<LastSky.END && tick==launch(index,wave(index,tick));
    }

    // Negative while the light climbs from the rider, then positive
    // during the knot's flash. Don't charge for shots past the deadline.
    static double flash(int index,double age) {
        int w=wave(index,(int)floor(age));
        int next=launch(index,w+1);
        if(next<LastSky.END && next-age<=10) return age-next;
        return w<0?99:age-launch(index,w);
    }

    private static Vec3[] arch(Vec3 a,Vec3 b,int index,boolean outer,int tick) {
        Vec3[] line=new Vec3[STEPS+1];
        line[0]=a;
        line[STEPS]=b;
        double t=tick+.53*max(0,tick-400), phase=index*2.39996323;
        double bend=phase+.033*t;
        // The outer plaits pass above and below pilots banking around the
        // towers. The inner ones dip through the arena at changing heights.
        double radius=outer?56+6.7*sin(bend):11+10*cos(bend);
        double y=outer?13+14*sin(.029*t-phase):6+10*sin(.04*t+phase);
        Vec3 mid=a.lerp(b,.5), dir=new Vec3(mid.x,0,mid.z).normalize();
        Vec3 bow=dir.scale(radius).add(0,y,0).subtract(mid);
        double twist=9*sin(bend*.81)+(outer?7:-4);
        Vec3 shear=new Vec3(-dir.z*twist,8*cos(.039*t-phase),dir.x*twist);
        for(int j=1;j<STEPS;j++) {
            double u=(double)j/STEPS;
            double arc=4*u*(1-u), curl=arc*(2*u-1);
            line[j]=new Vec3(a.x+(b.x-a.x)*u+bow.x*arc+shear.x*curl,
                    a.y+(b.y-a.y)*u+bow.y*arc+shear.y*curl,
                    a.z+(b.z-a.z)*u+bow.z*arc+shear.z*curl);
        }
        return line;
    }

    static final class Wire {
        final int source,target;
        final Vec3[] before,now;
        final int elapsed,travel,hold;

        Wire(int id,int tick,Vec3[] prev,Vec3[] knots,Wire old) {
            source=id/2;
            boolean outer=(id&1)!=0;
            target=(source+(outer?2:3))%NODES;
            before=old==null?arch(prev[source],prev[target],source,outer,tick-1):old.now;
            now=arch(knots[source],knots[target],source,outer,tick);
            int w=wave(source,tick);
            if(((w+source)&1)!=(id&1)) w--;
            int birth=w<0?-100:launch(source,w);
            elapsed=tick-birth;
            travel=birth<400?19:15;
            hold=birth<400?6:7;
        }
        // Each chord is hot for a fraction of the sweep. Telegraph and
        // afterglow on adjacent chords have no collision.
        int phase(int j) { return elapsed-j*travel/STEPS; }
        boolean live(int j) { return phase(j)>=0 && phase(j)<hold; }
    }

    static final class Frame {
        final int tick;
        final Vec3[] prev=new Vec3[NODES], knots=new Vec3[NODES];
        final Wire[] wires=new Wire[2*NODES];
        Frame(int tick,Frame old) {
            this.tick=tick;
            for(int i=0;i<NODES;i++) {
                prev[i]=old==null?node(i,tick-1):old.knots[i];
                knots[i]=node(i,tick);
            }
            for(int i=0;i<wires.length;i++)
                wires[i]=new Wire(i,tick,prev,knots,old==null?null:old.wires[i]);
        }
    }

    // One immutable slice per clock tick, shared by every pilot or every
    // fractional render pass on the same thread. No per-wire network traffic.
    private static final ThreadLocal<Frame> CURRENT=new ThreadLocal<>();
    static Frame frame(int tick) {
        Frame f=CURRENT.get();
        if(f==null || f.tick!=tick) {
            f=new Frame(tick,f!=null && f.tick==tick-1?f:null);
            CURRENT.set(f);
        }
        return f;
    }

    static boolean hit(Vec3 before,Vec3 now,int tick) {
        if(tick<FIRST || tick>=LastSky.END) return false;
        for(Wire wire:frame(tick).wires) {
            if(wire.elapsed<0 || wire.elapsed>=wire.travel+wire.hold) continue;
            for(int j=0;j<STEPS;j++) {
                if(wire.live(j) && LastThread.crosses(before,now,
                        wire.before[j],wire.before[j+1],wire.now[j],wire.now[j+1],HIT)) return true;
            }
        }
        return false;
    }
}
