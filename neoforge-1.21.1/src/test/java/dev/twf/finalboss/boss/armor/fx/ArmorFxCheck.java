package dev.twf.finalboss.boss.armor.fx;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Standalone replay with real Vec3, server spear directions and the exact renderer
 * geometry. No GLFW, player save, packet injection or game registry is needed. */
public final class ArmorFxCheck {
    private static final Vec3 ZERO = Vec3.ZERO, Z = new Vec3(0, 0, 1), EYE = new Vec3(0, 1.62, -6);
    private static int samples, maximum;

    private static void check(boolean ok, String failure) {
        if (!ok) throw new AssertionError(failure);
    }

    private static void close(Vec3 got, Vec3 expected, String label) {
        check(got.distanceTo(expected) < 1.e-7, label + ": " + got + " != " + expected);
    }

    private static void timing() {
        ArmorState s = new ArmorState();
        check(!s.receive(10, "stars", ZERO, ZERO, 3, 0), "tracking chime");
        check(s.stars == 3 && s.active(11), "stars lost");
        check(s.receive(12, "open", ZERO, ZERO, 34, 60), "cast");
        check(s.stars == 0 && s.open.live(71) && !s.open.live(72), "open window");
        check(!s.receive(15, "ward", ZERO, ZERO, 600, 57), "ward snapshot chime");
        check(s.receive(17, "ward", ZERO, ZERO, 232, 55), "ward hit");
        check(s.receive(18, "break", ZERO, ZERO, 0, 1), "shatter");
        check(s.shattered && s.fracture.live(21) && s.open.live(21), "ward canceled wings");
        s.receive(22, "ward", ZERO, ZERO, 600, 60);
        s.receive(23, "cancel", ZERO, ZERO, 34, 0);
        check(!s.open.live(23) && s.ward.live(23) && !s.fracture.live(23), "shared ward");
        check(!s.receive(25, "break", ZERO, ZERO, 0, 0), "normal release sounded like a hit");
        check(!s.receive(26, "open", ZERO, ZERO, 45, 19) && s.open.age(26) == 41, "late track");
        s.receive(27, "cancel", ZERO, ZERO, 34, 0);
        check(s.open.live(27), "stale cancel");
        check(!s.active(45), "expired guard");
        s.receive(50, "warn", ZERO, Z, 7, 3);
        check(s.active(52) && !s.active(53), "warning TTL");
        s.receive(54, "warn", ZERO, Z, 4, 3);
        s.receive(55, "warn", ZERO, ZERO, 0, 0);
        check(!s.active(55), "warning clear");
        s.receive(56, "crack", ZERO, ZERO, 60, 0);
        s.receive(58, "toll", ZERO, ZERO, 10, 0);
        check(s.toll && s.bell.live(67) && !s.active(68), "toll did not close crack");
    }

    private static void flight() {
        Vec3 origin = new Vec3(1234.375, 83.75, -170.55);
        for (int yaw = -180; yaw < 180; yaw += 15) {
            double a = toRadians(yaw);
            Vec3 first = new Vec3(-sin(a), 0, cos(a));
            var state = new ArmorState();
            state.receive(100, "salvo", origin, first, 45, 10);
            var f = state.flight;
            check(f.elapsed(100) == 0 && f.elapsed(111) == 10, "interpolation");
            for (int lane = 0; lane < 12; lane++) {
                double angle = a + lane * PI / 6;
                Vec3 dir = new Vec3(-sin(angle), 0, cos(angle));
                for (int q = 0; q <= 44; q++) {
                    close(f.tip(lane, q * .25), origin.add(dir.scale(min(8, q * .2))), "range/yaw/height");
                    samples++;
                }
            }
            Vec3 point = origin.add(f.axis[3].scale(2.13));
            check(!state.receive(103, "impact", point, f.axis[3], 3, 44), "stale impact");
            check(state.receive(103, "impact", point, f.axis[3], 3, 45), "missing impact");
            check(!state.receive(103, "impact", origin, f.axis[3], 3, 45), "duplicate impact");
            check(!state.receive(103, "impact", origin, f.axis[4], 4, 45), "stacked hit sounds");
            close(f.tip(3, 2.5), origin.add(f.axis[3].scale(2)), "fractional travel");
            close(f.tip(3, 3), point, "truncation");
            close(f.tip(4, 10), origin, "zero length shot");
            close(f.tip(2, 10), origin.add(f.axis[2].scale(8)), "other lane");
            state.receive(108, "impact", point, f.axis[3], 12, 45);
            state.receive(108, "impact", origin, f.axis[0], 0, 45);
            close(f.tip(0, f.elapsed(108)), origin, "late cut");
            state.receive(109, "cancel", ZERO, ZERO, 45, 0);
            check(state.flight == null && !state.active(109), "canceled flight");
        }
    }

    private static void hud() {
        check(ArmorHud.pointer(400, 260, 1, 0, 1, 0, 0, 1, .8, 1.43) == null, "visible arrow");
        var right = ArmorHud.pointer(400, 260, 1, 0, 1, PI / 2, 2, 1, 2, 3);
        var left = ArmorHud.pointer(400, 260, -3, 0, 1, -PI / 2, -2, 1, .8, 1.43);
        var rear = ArmorHud.pointer(400, 260, 0, 0, -1, PI, 0, 3, .8, 1.43);
        check(right.x() > 370 && right.elevation() > 0, "zoom/right/high");
        check(left.x() < 30 && left.elevation() < 0, "left/low");
        check(rear.x() == 200 && rear.y() > 180 && rear.elevation() == 0, "rear");
    }

    private static final class Probe implements ArmorCanvas {
        int operations, quads, trails;
        final List<Vec3> stars = new ArrayList<>();
        void accept(double size, double power, Vec3... pts) {
            check(Double.isFinite(size + power) && size >= 0 && power >= 0, "invalid width/power");
            for (Vec3 p : pts) check(Double.isFinite(p.lengthSqr()) && p.lengthSqr() < 10000, "invalid vertex");
            operations++;
        }
        public void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb) { quads++; accept(1, 1, a, b, c, d); }
        public void beam(Vec3 a, Vec3 b, double w, int rgb, double power) { accept(w, power, a, b); }
        public void stroke(Vec3 a, Vec3 b, Vec3 x, Vec3 y, int from, int to, double hot, double cold) {
            trails++;
            accept(hot, cold, a, b, x, y);
        }
        public void star(Vec3 p, double r, int c, double k) { stars.add(p); accept(r, k, p); }
        public void disc(Vec3 p, double r, int c, double k) { accept(r, k, p); }
        public void pool(Vec3 p, double r, int c, double k) { accept(r, k, p); }
        public void ring(Vec3 p, double r, double w, int c, double k) { accept(r + w, k, p); }
    }

    private static Probe draw(ArmorState state, double t, boolean first, boolean low, Vec3 at) {
        Probe probe = new Probe();
        new ArmorScene(probe, first ? at.add(0, 1.62, 0) : EYE, Z, t, first, low,
                at, .43, 0, 1.8, false).draw(state);
        maximum = max(maximum, probe.operations);
        samples++;
        return probe;
    }

    private static void geometry() {
        ArmorState s = new ArmorState();
        s.receive(0, "stars", ZERO, ZERO, 3, 1);
        check(draw(s, 1, true, false, ZERO).operations == 0, "self stars in view");
        check(draw(s, 1, false, true, ZERO).stars.size() == 3, "missing low stars");
        s.receive(3, "open", ZERO, ZERO, 11, 60);
        var base = draw(s, 17, false, true, ZERO);
        Vec3 delta = new Vec3(.42, .77, -.1);
        var moved = draw(s, 17, false, true, delta);
        check(base.stars.size() == 13, "twelve tips plus chest");
        check(draw(s, 17, false, false, ZERO).operations > base.operations, "detail reduction");
        for (int i = 0; i < base.stars.size(); i++)
            close(moved.stars.get(i), base.stars.get(i).add(delta), "detached wing");
        s.receive(3, "ward", ZERO, ZERO, 600, 60);
        s.receive(3, "crack", ZERO, ZERO, 60, 0);
        s.receive(3, "echo", ZERO, Z, 24, 0);
        s.receive(3, "roots", ZERO, Z, 40, 0);
        for (int q = 12; q < 180; q++) {
            if (q == 40) s.receive(10, "toll", ZERO, ZERO, 10, 0);
            if (q == 60) s.receive(15, "break", ZERO, ZERO, 0, 1);
            if (q == 84) s.receive(21, "salvo", new Vec3(0, .9, 0), Z, 11, 10);
            if (q == 92) s.receive(23, "impact", new Vec3(0, .9, 1.4), Z, 0, 11);
            for (int mode = 0; mode < 4; mode++) draw(s, q * .25, mode % 2 == 1, mode >= 2, delta);
        }
        check(!s.active(45), "effects lingered");
        s.receive(46, "salvo", new Vec3(0, .9, 0), Z, 12, 10);
        Probe volley = draw(s, 52, false, true, delta);
        check(volley.stars.size() == 12 && volley.quads >= 120 && volley.trails > 0, "low spear geometry");
        for (int i = 0; i < 12; i++) close(volley.stars.get(i), s.flight.tip(i, 5).subtract(EYE), "shot anchor");
    }

    private static void farWorld() {
        Vec3 offset = new Vec3(28530011.1875, 0, -12144360.25);
        Vec3 start = new Vec3(-.15, 63.1875, .33);
        Vec3 dir = new Vec3(-.6, 0, .8);
        ArmorState here = new ArmorState(), far = new ArmorState();
        for (int t = 0; t <= 30; t++) {
            if (t == 0 || t == 13 || t == 18) {
                String cue = t == 0 ? "open" : t == 13 ? "salvo" : "impact";
                Vec3 origin = t == 18 ? start.add(dir.scale(3.5137)) : start;
                int a = t == 18 ? 0 : 99, b = t == 0 ? 60 : t == 13 ? 10 : 99;
                here.receive(t, cue, origin, dir, a, b);
                far.receive(t, cue, origin.add(offset), dir, a, b);
            }
            var a = new Probe();
            var b = new Probe();
            Vec3 feet = start.add(.07 * t, -.9, -.12 * t);
            Vec3 camera = start.add(.36, 1.7, -9.91);
            new ArmorScene(a, camera, Z, t + .3, false, false, feet, t * .14, 0, 1.8, false).draw(here);
            new ArmorScene(b, camera.add(offset), Z, t + .3, false, false, feet.add(offset), t * .14,
                    0, 1.8, false).draw(far);
            check(a.operations == b.operations && a.stars.size() == b.stars.size(), "far culling");
            for (int i = 0; i < a.stars.size(); i++) close(a.stars.get(i), b.stars.get(i), "far vertex");
            samples++;
        }
    }

    public static void main(String[] args) {
        timing();
        flight();
        hud();
        geometry();
        farWorld();
        System.out.println("ArmorFxCheck OK, " + samples + " samples, peak " + maximum + " canvas operations");
    }
}
