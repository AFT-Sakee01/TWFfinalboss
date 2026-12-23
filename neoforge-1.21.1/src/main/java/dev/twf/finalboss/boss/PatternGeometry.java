package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

/** The patterns are projected onto the roof, including during a jump. Only the hoof wave checks height. */
final class PatternGeometry {
    private PatternGeometry() {}

    static final int WALL_FORM = 10;
    // The first rack carries 9 waiting ticks and 15 of flight. A 25-tick path
    // is reserved for the slow opening volley in SpearFlight.crossing.
    static final int CROSS_LAUNCH=19, CROSS_PASS=CROSS_LAUNCH+2*SpearFlight.CROSS;
    static int wallLaunch(boolean low) { return low ? 30 : 40; }
    static int wallBeat(boolean low,int radius) { return low ? Math.min(110,radius*5) : 30; }
    // Opening attacks run at 60% of the advanced projectile speed. Round in the player's favour.
    private static int opening(int fast) { return (fast*5+2)/3; }
    static int wallDuration(boolean low,int radius) { return opening((wallBeat(low,radius)+1)/2); }
    static final int PIN_TICKS=12, CHARGE_TICKS=5;
    static final int PLUNGE_FLIGHT=10;
    static int plungeLock(int id) { return id==104?4:20; }
    static int plungeImpact(int id) { return id==104?20:40; }
    static int plungeLaunch(int id) { return plungeImpact(id)+1-PLUNGE_FLIGHT; }
    static final int TREMOR_HIT=20;
    static final int WIND_START=20, WIND_LENGTH=WIND_START+60;
    static double wallTravel(int radius,int duration,double elapsed) {
        return 2.0 * radius * Math.max(0, Math.min(1, elapsed / duration));
    }

    static final int SWEEP_START=16, SWEEP_HIT=25, GUARD_TICKS=40, COUNTER_DELAY=22;
    static final int SHIELD_START=24, SHIELD_PAUSE=12, SHIELD_CATCH=6;
    static int shieldReturn(int radius) { return (Math.max(30,3*radius)+1)/2; }
    static int shieldTravel(int radius) { return opening(shieldReturn(radius)); }
    static final int MOON_RISE=40, EDICT_LOCK=10, EDICT_END=EDICT_LOCK+15;
    static final int TRACK_TICKS=60, HOOF_DELAY=10, REVERSE=TRACK_TICKS+HOOF_DELAY, HOOF_END=REVERSE+TRACK_TICKS/2-1;
    static final int RIDER_INTERVAL=30, RIDER_RUN=10, RIDER_RISE=76, RIDER_DIVE=95, RIDER_IMPACT=RIDER_DIVE+14;
    static final int CLOCK_SEED=4, CLOCK_START=10;
    static int clockSweep(int radius) { return Math.max(40,4*Math.min(16,radius)); }
    static int clockEnd(int radius) { return CLOCK_START-1+clockSweep(radius); }
    static double clockAngle(int radius,double age) {
        double u=(age-(CLOCK_START-1))/clockSweep(radius);
        return Math.PI*.5*Math.max(0,Math.min(1,u));
    }

    // The hand is clipped to the square rim. A player can lie between both sampled
    // diameters even if the blade is more than half a block away at BOTH endpoints.
    static Vec3 clockArm(int r,int tick) {
        double a=clockAngle(r,tick);
        return radial(a,(r+.5)/Math.max(Math.cos(a),Math.sin(a)));
    }
    static boolean clockHit(Vec3 p,Vec3 from,Vec3 to) {
        if (p.horizontalDistanceSqr()<4) return true;
        if (Math.max(Math.abs(p.x),Math.abs(p.z))>Math.max(from.x,from.z)+1e-6) return false;
        double a=p.x*from.z-p.z*from.x, b=p.x*to.z-p.z*to.x;
        // The sign of the cross product changes on either side of the pivot.
        return a*b<=0 || segment(p,from.scale(-1),from)<=.5 || segment(p,to.scale(-1),to)<=.5;
    }
    static int outerBell(int radius) { return radius <= 10 ? 8 : radius; }
    static int bellDelay(int radius) { return 29 + 5 * (outerBell(radius) - 8); }

    /** Positions of a ballistic cue, in world or camera-relative coordinates. */
    static Vec3 trajectory(Fx.Cue kind,Vec3 from,Vec3 to,double u) {
        Vec3 p=from.lerp(to,u);
        if (kind==Fx.Cue.PLUNGE) return from.lerp(to,u*u);
        if (kind==Fx.Cue.BOUNCE) return p.add(0,4*Math.sin(Math.PI*u),0);
        if (kind==Fx.Cue.PIN || kind==Fx.Cue.ARC)
            return p.add(0,4*u*(1-u)*Math.min(5.,from.distanceTo(to)*.215),0);
        return p;
    }

    static Vec3 direction(Vec3 from, Vec3 to) {
        Vec3 v = to.subtract(from).multiply(1, 0, 1);
        return v.horizontalDistanceSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : v.normalize();
    }

    static Vec3 radial(double radians, double length) {
        return new Vec3(Math.cos(radians) * length, 0, Math.sin(radians) * length);
    }

    static double distance(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    static double segment(Vec3 p, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, len = dx * dx + dz * dz;
        if (len < 1e-8) return distance(p, a);
        double t = ((p.x - a.x) * dx + (p.z - a.z) * dz) / len;
        return distance(p, a.lerp(b, Math.max(0, Math.min(1, t))));
    }

    private static double cross(Vec3 a, Vec3 b, Vec3 c) {
        return (b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x);
    }

    static boolean inside(Vec3 p, Vec3 a, Vec3 b, Vec3 c) {
        // Keep a thin or degenerate line of pins a viable way to defuse the trap.
        if (Math.abs(cross(a, b, c)) < .01) return false;
        double ab = cross(a, b, p), bc = cross(b, c, p), ca = cross(c, a, p);
        return ab > 0 && bc > 0 && ca > 0 || ab < 0 && bc < 0 && ca < 0;
    }

    static int plunge(Vec3 p, Vec3 landing) {
        double x = Math.abs(p.x - landing.x), z = Math.abs(p.z - landing.z);
        return x * x + z * z <= 9 ? 32 : 0;
    }

    static boolean swept(double coord, double a, double b, double halfWidth) {
        return coord >= Math.min(a, b) - halfWidth && coord <= Math.max(a, b) + halfWidth;
    }

    /** Evenly tile the whole width. All gap centres are reachable within five blocks. */
    static double[] gaps(int radius) {
        int count = Math.max(1, (int) Math.ceil(radius / 5.0));
        double[] result = new double[count];
        for (int i = 0; i < count; i++) result[i] = radius * ((2.0 * i + 1) / count - 1);
        return result;
    }

    static boolean open(double axis, double[] gaps) {
        for (double gap : gaps) if (Math.abs(axis - gap) <= 2) return true;
        return false;
    }

    // A second formation is only used on a full-size roof. Old openings become
    // the centre of solid segments. Each approach can turn towards the middle.
    static double[] trailingGaps(int radius,double[] first) {
        if (radius<20) return new double[0];
        double[] result=new double[first.length-1];
        for (int i=0;i<result.length;i++) result[i]=(first[i]+first[i+1])*.5;
        return result;
    }

    static boolean open(double axis,double[] gaps,double halfWidth) {
        for (double gap:gaps) if (Math.abs(axis-gap)<=halfWidth) return true;
        return false;
    }

    static Vec3 shield(Vec3 center, int radius, double z, double progress, boolean returning) {
        double x = radius * (returning ? 1 - progress * 2 : progress * 2 - 1);
        double bow = Math.min(7, radius * .65) * (z > 0 ? -1 : 1);
        return center.add(x, 0, z + (returning ? Math.sin(Math.PI * progress) * bow : 0));
    }
}
