package dev.twf.finalboss.weapon.staff;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.weapon.staff.StaffLight.sat;
import static java.lang.Math.*;

/** The two emitters, prism flash and six paired petals, in camera space. */
final class EclipseArt {
    private static final int SUN = 0xffb23e, AMBER = 0xff6b22, ICE = 0xa4eaff, VIOLET = 0x9963ff;
    private static final int WHITE = 0xfff9ee, DARK = 0x120f2d;
    private static final double TAU = PI * 2;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private EclipseArt() {}

    private static boolean fine(StaffLight g, Vec3 p) {
        return !g.minimal && p.lengthSqr() < 26 * 26;
    }

    static void emitter(StaffLight g, Vec3 p, boolean moon, double time, double size, double power) {
        if (p.dot(g.look) < .25 || power < .01) return;
        double r = min(size, p.length() * .094);
        int hue = moon ? ICE : SUN;
        boolean detail = fine(g, p);
        int n = detail ? 32 : 16;
        double spin = time * .055;
        double a0 = moon ? .84 + .11 * sin(spin) : spin;
        double arc = moon ? 1.46 * PI : TAU;
        g.halo(p, r * 1.85, moon ? VIOLET : AMBER, power * .26);
        Vec3 outer = g.polar(p, a0, r), inner = outer;
        for (int j = 1; j <= n; j++) {
            double t = (double) j / n, a = a0 + arc * t;
            Vec3 next = g.polar(p, a, r);
            Vec3 edge = g.polar(p, a, r * (1 - .34 * sin(PI * t)));
            if (moon) {
                g.face(outer, next, edge, inner, j % 4 < 2 ? 0xb6baff : ICE, .87 * power);
                g.line(inner, edge, r * .088, VIOLET, power);
            } else {
                g.face(outer, next, p, p, DARK, .82 * power);
            }
            g.line(outer, next, r * .37, hue, power * .63);
            g.line(outer, next, r * .096, WHITE, power);
            if ((j & 1) == 0) {
                Vec3 tip = g.polar(p, a, r * (moon ? 1.18 : (j % 4 == 0 ? 1.43 : 1.22)));
                g.taper(outer, tip, r * .11, .001, hue, power, power * .44);
                if (detail && j % 8 == 0) g.star(tip, r * .28, hue, power);
            }
            outer = next;
            inner = edge;
        }
        if (moon) g.star(g.polar(p, spin, r * .42), .46 * r, ICE, power);
    }

    static void ray(StaffLight g, StaffBeam beam, boolean moon, double age) {
        if (age > 9) return;
        Vec3 a = beam.from().subtract(g.eye), b = beam.to().subtract(g.eye);
        double fade = sat((9 - age) / 7), flash = exp(-age * .42);
        int hue = moon ? ICE : SUN, rim = moon ? VIOLET : AMBER;
        emitter(g, a, moon, age, (.22 + flash * .17) * fade, fade);
        Vec3 axis = b.subtract(a).normalize();
        if (axis.lengthSqr() > .01) {
            // A broad, colored envelope and a narrow ivory core. Endpoint clamps keep
            // the player's own muzzle and grazes from blanketing the first-person view.
            g.line(a, b, .28 + flash * .32, rim, (.36 + .21 * flash) * fade);
            g.line(a, b, .11 + .10 * flash, hue, .98 * fade);
            g.line(a, b, .029 + .052 * flash, WHITE, fade);
            Vec3 side = axis.cross(abs(axis.y) > .96 ? g.left : UP).normalize();
            double dist = a.distanceTo(b);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 offset = side.scale(sign * (.17 + .29 * (1 - flash)));
                Vec3 start = a.add(offset.scale(min(1, a.length() * .13)));
                Vec3 end = b.add(offset.scale(min(1, b.length() * .13)));
                g.line(start, end, .038, sign < 0 ? hue : rim, .73 * fade);
            }
            double u = sat(age / 4);
            Vec3 tip = a.lerp(b, u);
            g.taper(tip, tip.subtract(axis.scale(min(1.4, dist * u))), .11, .01, WHITE, fade, 0);
            g.star(tip, .26, hue, fade);
        }
        if (beam.blocked()) impact(g, b, moon, age, false);
    }

    static void eclipse(StaffLight g, Vec3 p, double age) {
        if (age > 10 || p.dot(g.look) < .28) return;
        double fade = sat((10 - age) / 7) * sat((p.length() - .36) * 1.25);
        if (fade < .01) return;
        double radius = min(p.length() * .068, .16 + .29 * sin(PI * age / 10));
        // A dark solar disc splits into two rotating arcs, then leaves a narrow corona.
        int count = fine(g, p) ? 32 : 16;
        Vec3 last = g.polar(p, age * .23, radius);
        for (int i = 1; i <= count; i++) {
            double angle = age * .23 + i * TAU / count;
            Vec3 next = g.polar(p, angle, radius);
            int hue = i <= count / 2 ? SUN : ICE;
            g.face(last, next, p, p, DARK, .93 * fade);
            g.line(last, next, radius * .65, i <= count / 2 ? AMBER : VIOLET, fade * .72);
            g.line(last, next, radius * .14, WHITE, fade);
            if (i % 4 == 0) {
                Vec3 tip = g.polar(p, angle, radius * (1.2 + age * .26));
                g.taper(next, tip, radius * .12, .001, hue, fade, 0);
                g.star(tip, radius * .47, hue, fade);
            }
            last = next;
        }
        g.star(p, .93, WHITE, exp(-age * .87) * fade);
    }

    static void petal(StaffLight g, EclipseBloom bloom, int index, double age, int end, double stop, boolean hit) {
        int first = EclipseBloom.delay(index);
        double last = min(stop, min(end, first + EclipseBloom.FLIGHT));
        if (age <= first || last <= first || age > last + 5) return;
        double head = min(last, age);
        Vec3 p = bloom.sample(index, head).subtract(g.eye);
        if (p.dot(g.look) < .16) return;
        double power = sat((p.length() - .32) * 1.7) * sat((age - first) * 1.2);
        if (power < .01) return;
        boolean moon = EclipseBloom.silver(index);
        int hue = moon ? ICE : SUN, outer = moon ? VIOLET : AMBER;
        double length = fine(g, p) ? 4.5 : 2.5;
        double tail = max(first, age - length);
        // Follow the same whole-tick chords as the server, including the final partial chord.
        Vec3 a = p;
        for (double t = head; t > tail; ) {
            double before = max(tail, ceil(t) - 1);
            Vec3 b = bloom.sample(index, before).subtract(g.eye);
            double w0 = sat(1 - (age - t) / length), w1 = sat(1 - (age - before) / length);
            g.taper(a, b, .16 * w0, .16 * w1, outer, power * w0 * .74, power * w1 * .74);
            g.taper(a, b, .043 * w0, .043 * w1, hue, power * w0, power * w1);
            a = b;
            t = before;
        }
        if (age < last) {
            Vec3 motion = p.subtract(bloom.sample(index, head - .5).subtract(g.eye)).normalize();
            crystal(g, p, motion, moon, power);
        } else if (Double.isFinite(stop)) {
            impact(g, p, moon, age - last, hit);
        } else {
            g.star(p, .13, hue, power * sat(1 - (age - last) / 3));
        }
    }

    // A bipyramid aligned to the flight tangent keeps a distinct silhouette in daylight.
    private static void crystal(StaffLight g, Vec3 p, Vec3 axis, boolean moon, double power) {
        int hue = moon ? ICE : SUN, accent = moon ? VIOLET : AMBER;
        double size = min(EclipseBloom.HALF_SIZE, p.length() * .06);
        Vec3 x = axis.cross(UP).normalize().scale(size * .68), y = axis.cross(x);
        Vec3 tip = p.add(axis.scale(size)), base = p.subtract(axis.scale(size * 1.28));
        Vec3 a = p.add(x), b = p.add(y), c = p.subtract(x), d = p.subtract(y);
        g.face(a, b, tip, tip, WHITE, power);
        g.face(b, c, tip, tip, hue, power);
        g.face(c, d, tip, tip, accent, power);
        g.face(d, a, tip, tip, hue, power);
        g.face(a, b, base, base, hue, power);
        g.face(b, c, base, base, accent, power);
        g.face(c, d, base, base, DARK, power);
        g.face(d, a, base, base, accent, power);
        g.halo(p, size * 2.1, accent, .66 * power);
        g.star(p, size * 1.51, hue, power);
    }

    static void impact(StaffLight g, Vec3 p, boolean moon, double age, boolean hit) {
        double power = sat(1 - age / 5) * sat((p.length() - .3) * 1.4);
        if (power < .01 || p.dot(g.look) < .25) return;
        int colour = moon ? ICE : SUN;
        g.star(p, hit ? .53 : .32, colour, power);
        if (!fine(g, p)) return;
        int n = hit ? 8 : 5;
        for (int i = 0; i < n; i++) {
            double angle = i * TAU / n + (moon ? .39 : .08);
            double r = (.08 + .095 * age) * (i % 2 == 0 ? 1 : .7);
            g.taper(g.polar(p, angle, r), g.polar(p, angle, r * .48),
                    .042, .004, i % 2 == 0 ? WHITE : colour, power, 0);
        }
    }

    static void spark(StaffLight g, StaffBeam beam, double age) {
        Vec3 a = beam.from().subtract(g.eye), b = beam.to().subtract(g.eye);
        if (a.lengthSqr() > 48 * 48) return;
        double u = sat(age / 2);
        Vec3 p = a.lerp(b, u);
        double power = sat(1 - age / 5);
        g.taper(p, a, .064, .007, SUN, power, 0);
        g.star(p, .18, SUN, power);
        if (age >= 2) impact(g, b, false, age - 2, false);
    }
}
