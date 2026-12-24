package dev.twf.finalboss.boss.armor.fx;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.armor.fx.ArmorScene.*;
import static java.lang.Math.*;

final class SalvoArt {
    private SalvoArt() {}

    static void draw(ArmorScene s, ArmorState.Flight flight) {
        double t = flight.elapsed(s.now);
        double fold = smooth((s.now - flight.start) / 3.5);
        Vec3 center = flight.origin.subtract(s.eye);
        if (fold < 1) {
            GuardArt.wings(s, s.heart.subtract(s.front.scale(.53)), s.right, s.up, s.front, 1, flight, fold);
            s.g.disc(center, .66, GOLD, (s.first ? .22 : .82) * (1 - fold));
        }
        if (t < 7) GuardArt.dial(s, center.add(0, -.85, 0), flight.axis[0], 1, smooth(t / 7));
        for (int i = 0; i < ArmorState.Flight.COUNT; i++) {
            double after = t - flight.contact[i];
            if (after > 7) continue;
            Vec3 tip = flight.tip(i, t).subtract(s.eye);
            int j = i < 6 ? i : 11 - i;
            int face = GuardArt.FACE[j], shade = GuardArt.SHADE[j];
            Vec3 dir = flight.axis[i];
            double span = min(2.86, tip.distanceTo(center));
            double power = smooth(span / .72) * unit(1 - after / 2.3) * (s.first ? .7 : 1);
            Vec3 tail = tip.subtract(dir.scale(span));
            s.trail(tip, tail, .168, face, shade, .77 * power);
            if (after < 0) {
                if (span > .02 && tip.dot(s.look) > .18)
                    lance(s, tip, dir, tail, span, i + .34 * t, face, shade, power);
            } else if (flight.hit[i] != null) {
                burst(s, tip, flight.normal[i], face, shade, after);
            } else if (after < 2.3) {
                s.g.star(tip, .12, face, power);
            }
        }
    }

    private static void lance(ArmorScene s, Vec3 tip, Vec3 dir, Vec3 tail, double span,
                              double roll, int face, int shade, double power) {
        double k = power * s.near(tip);
        if (k <= .01) return;
        // The farthest vertex is the exact hit-test center. The broadest barbs
        // stay inside the server's quarter-block collision radius.
        double length = min(span, 1.36);
        double width = .112 * length;
        Vec3 rim = tip.subtract(dir.scale(length * .37));
        Vec3 end = tip.subtract(dir.scale(length * .76));
        Vec3 heel = tip.subtract(dir.scale(length));
        Vec3 side = dir.cross(UP);
        for (int j = 0; j < 4; j++) {
            double u = roll + j * PI / 2;
            Vec3 offset = side.scale(width * cos(u)).add(UP.scale(width * sin(u)));
            Vec3 a = rim.add(offset), b = rim.add(dir.cross(offset));
            s.g.quad(tip, a, b, tip, paint((j & 1) == 0 ? face : shade, k));
            s.g.quad(a, end, b, b, paint((j & 1) == 0 ? shade : face, .95 * k));
            s.g.beam(tip, a, .023, WHITE, .58 * k);
            if (j % 2 == 0) {
                Vec3 barb = end.add(offset.scale(1.47));
                s.g.quad(a, barb, heel, end, paint(face, .86 * k));
                s.g.beam(a, barb, .033, face, k);
                if (!s.low) s.trail(barb, tail, .056, face, shade, k);
            }
        }
        s.g.beam(tip, heel, .049, WHITE, .83 * k);
        s.g.star(tip, .15, face, .87 * k);
        s.g.disc(rim, .28, face, .39 * k);
    }

    private static void burst(ArmorScene s, Vec3 p, Vec3 dir, int face, int shade, double age) {
        double k = unit(1 - age / 7) * s.near(p);
        if (k < .01 || p.dot(s.look) < -.5) return;
        s.g.star(p, .32 * k, WHITE, k);
        s.g.disc(p, .52, face, k);
        Vec3 side = dir.cross(UP);
        int count = s.low ? 3 : 8;
        for (int i = 0; i < count; i++) {
            double angle = i * 2.399963;
            Vec3 out = side.scale(cos(angle)).add(UP.scale(sin(angle)));
            Vec3 v = out.scale(.082 + .037 * cos(15 * i)).subtract(dir.scale(.033 + .012 * sin(i)));
            Vec3 q = p.add(v.scale(age)).add(0, -.009 * age * age, 0);
            Vec3 axis = out.scale(.122 * k).add(dir.scale(.093 * sin(i + age)));
            s.crystal(q, q.add(axis), out.cross(dir).scale(.043 * k), face, shade, k);
            if (!s.low) s.trail(q, q.lerp(p, .59), .047, face, shade, k);
        }
    }
}
