package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The four leading lances and the smaller splinters share a single clock.
 * These paths never enter a gameplay hit list. */
final class DyingStar {
    static final int BURST=20, END=84, LEADING=4, LANCES=32;
    private static final Vec3[] VELOCITIES=new Vec3[LANCES];
    static {
        // Interleave a low skirt, a crown of high lances and four steep,
        // descending splinters. All directions share the same epoch.
        VELOCITIES[0]=new Vec3(5.3,.88,1.61);
        VELOCITIES[1]=new Vec3(-3.92,1.97,3.72);
        VELOCITIES[2]=new Vec3(-1.3,1.3,-5.26);
        VELOCITIES[3]=new Vec3(.44,5.76,-.34);
        for(int i=LEADING;i<LANCES;i++) {
            double a=2.399963229728653*i+.24;
            double y=switch(i%4) {
                case 0 -> .048+.116*sin(i*1.74);
                case 1 -> .21+.25*cos(i*.87);
                case 2 -> .52+.45*sin(i*.96+.3);
                default -> i%8==3?-.22-.74*abs(sin(.31*i)):.81+.15*cos(i*.73);
            };
            double r=sqrt(1-y*y);
            // Even the slowest cosmetic splinter must clear the 200-block sky radius.
            double speed=max(201.0/(END-BURST),4.04+.96*sin(.31+3.72*i));
            VELOCITIES[i]=new Vec3(cos(a)*r,y,sin(a)*r).scale(speed);
        }
    }
    private DyingStar() {}

    static Vec3 center(Vec3 feet,double t) {
        double u=min(1,max(0,(t-8)/12));
        return feet.add(0,1.58+.26*max(0,1-t/8)+.52*u*u*(3-2*u),0);
    }
    static Vec3 velocity(int i) { return VELOCITIES[i]; }
    static Vec3 point(Vec3 feet,int i,double t) {
        return center(feet,t).add(velocity(i).scale(max(0,t-BURST)));
    }
}
