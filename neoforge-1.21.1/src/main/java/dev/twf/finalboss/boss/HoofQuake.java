package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

/** A low pressure front from one hoof impact. Time is counted from the actual landing tick. */
final class HoofQuake {
    static final int LOAD=5;
    static final double CLEARANCE=.48;
    private static final double HALF_WIDTH=.30;
    static final int SPLIT=12, CLOSE=SPLIT+2;
    static final double ROOT=1.95, TIP=5.95, WIDTH=.55;

    private HoofQuake() {}

    static int life(int r) {
        return Math.min(20,Math.max(16,14+r/4));
    }

    static double front(int r,int age) {
        int t=Math.max(0,Math.min(age,life(r)));
        // The hot rim gathers within the original 1.8-block impact before leaving the crater.
        if(t<=LOAD) return 1.45*t/LOAD;
        double speed=.54+.011*Math.max(0,Math.min(r,24));
        return 1.45+(t-LOAD)*speed;
    }

    // Only the final bounce of a pass stores a heading. Aim back along the actual
    // incoming hop, including any displacement when it snapped to a usable roof tile.
    static int fork(Vec3 origin,Vec3 previous) {
        double angle=Math.atan2(previous.z-origin.z,previous.x-origin.x);
        return 1+((int)Math.round(angle*32768/Math.PI)&0xffff);
    }
    static Vec3 branch(int fork,int sign) {
        return PatternGeometry.radial((fork-1)*Math.PI/32768+sign*Math.PI/4,1);
    }

    static boolean hits(Vec3 pos,Vec3 origin,int r,int age) {
        return hits(pos,origin,r,age,0);
    }

    static boolean hits(Vec3 pos,Vec3 origin,int r,int age,int fork) {
        if(age<=LOAD || age>life(r)) return false;
        if(pos.y>=origin.y+CLEARANCE || pos.y<origin.y-.70) return false;
        double dx=pos.x-origin.x, dz=pos.z-origin.z, dist2=dx*dx+dz*dz;
        // Cover the whole annulus traversed this server tick, including a player's half-width.
        double inner=front(r,age-1)-HALF_WIDTH, outer=front(r,age)+HALF_WIDTH;
        if(dist2>=inner*inner && dist2<=outer*outer) return true;
        if(fork==0 || age<SPLIT || age>=CLOSE) return false;
        for(int sign=-1;sign<=1;sign+=2) {
            Vec3 d=branch(fork,sign);
            if(PatternGeometry.segment(pos,origin.add(d.scale(ROOT)),origin.add(d.scale(TIP)))<=WIDTH) return true;
        }
        return false;
    }
}
