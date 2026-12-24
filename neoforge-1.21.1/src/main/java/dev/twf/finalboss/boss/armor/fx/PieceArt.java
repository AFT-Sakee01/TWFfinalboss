package dev.twf.finalboss.boss.armor.fx;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.armor.fx.ArmorScene.*;
import static java.lang.Math.*;

final class PieceArt {
    private PieceArt() {}

    // The lightning cut through the static dial uses the same profile as the armor mesh.
    private static final double[] CUT = {.16, .14, -.26, .18, -.26, .07, -.12, 0};
    private static final double[] HEIGHT = {2.13, 1.23, .72, .17, -.43, -.98, -1.44, -2.06};

    static void seam(ArmorScene s, double split, double amount, double light) {
        Vec3 prev = null;
        for (int i = 0; i < CUT.length; i++) {
            Vec3 p = s.heart.add(s.right.scale(split + CUT[i] / 16)).add(s.up.scale(HEIGHT[i] / 16));
            if (i != 0) {
                double k = unit(amount * 7 - i + 1);
                if (k == 0) break;
                Vec3 end = prev.lerp(p, k);
                s.g.beam(prev, end, .049, GOLD, light);
                s.g.beam(prev, end, .018, WHITE, light);
            }
            prev = p;
        }
    }

    static void bell(ArmorScene s, ArmorState.Pulse pulse, boolean toll) {
        double age = pulse.age(s.now);
        double k = pulse.fade(s.now, toll ? 6 : 4);
        double gap = .052 * k * (toll ? 1 - smooth(age / 2.5) : smooth(age / 4));
        for (int side = -1; side <= 1; side += 2) {
            Vec3 center = s.heart.add(s.right.scale(side * gap));
            Vec3 prev = center.add(s.up.scale(.133));
            for (int i = 1; i <= 12; i++) {
                double angle = PI * i / 12;
                Vec3 axis = s.right.scale(side * sin(angle)).add(s.up.scale(cos(angle)));
                Vec3 next = center.add(axis.scale(.133));
                s.g.quad(center, prev, next, center, paint(0x271438, .94 * k));
                s.g.quad(prev, next, next.lerp(center, .14), prev.lerp(center, .14),
                        paint(i < 7 ? GOLD : 0xc47730, k));
                if (i % 2 == 1) s.g.beam(next, next.add(axis.scale(.034)), .021, GOLD, k);
                prev = next;
            }
            seam(s, side * gap, toll ? 1 : smooth((age + 1) / 4), k * .75);
        }
        if (toll) {
            double hit = exp(-abs(age - 2.5) * .52);
            s.g.star(s.heart, .35 * hit, WHITE, hit);
            s.g.disc(s.heart, .55, GOLD, hit);
        } else s.g.disc(s.heart, .26, GOLD, k * (.52 + .22 * sin(age * .39)));
    }

    /** Oriented cuboid between two joints. The decoy stays a Minecraft silhouette
     * even if an observer walks around it or viewed armor geometry isn't loaded. */
    private static void part(ArmorScene s, Vec3 a, Vec3 b, Vec3 side, double w, double d, double k) {
        Vec3 x = side.scale(w), z = b.subtract(a).cross(side).normalize().scale(d);
        Vec3 a0 = a.add(x).add(z), a1 = a.subtract(x).add(z);
        Vec3 a2 = a.subtract(x).subtract(z), a3 = a.add(x).subtract(z);
        Vec3 b0 = b.add(x).add(z), b1 = b.subtract(x).add(z);
        Vec3 b2 = b.subtract(x).subtract(z), b3 = b.add(x).subtract(z);
        var g = s.g;
        g.quad(a0, a1, b1, b0, paint(0x308ee9, .57 * k));
        g.quad(a1, a2, b2, b1, paint(0x3544cf, .46 * k));
        g.quad(a2, a3, b3, b2, paint(0x2372de, .47 * k));
        g.quad(a3, a0, b0, b3, paint(0x489dff, .48 * k));
        g.quad(a0, a1, a2, a3, paint(BLUE, .45 * k));
        g.quad(b0, b1, b2, b3, paint(ICE, .61 * k));
        g.beam(a0, b0, .027, ICE, .72 * k);
        g.beam(b2, b3, .025, ICE, k);
    }

    static void echo(ArmorScene s, ArmorState.Pulse pulse) {
        double t = pulse.age(s.now), step = smooth(t / 7);
        Vec3 dir = horizontal(pulse.dir(), s.forward), side = dir.cross(UP);
        Vec3 p = pulse.at().subtract(s.eye).add(dir.scale(.5 * step));
        double k = pulse.fade(s.now, 9) * s.near(p.add(0, 1.3, 0));
        if (k < .01) return;
        Vec3 hip = p.add(0, .72 + .04 * sin(PI * step), 0);
        Vec3 neck = hip.add(dir.scale(.13)).add(0, .68, 0);
        part(s, hip, neck, side, .25, .16, k);
        part(s, neck, neck.add(0, .49, 0), side, .25, .25, k);
        Vec3 mask = neck.add(dir.scale(.257)).add(0, .18, 0);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 out = side.scale(sign);
            s.g.beam(mask, mask.add(out.scale(.21)).add(0, .072, 0), .049, ICE, k);
            Vec3 joint = hip.add(out.scale(.129));
            double stride = sign * (.18 - .42 * step);
            Vec3 knee = joint.add(dir.scale(.105 + stride * .52)).add(0, -.339, 0);
            Vec3 boot = p.add(out.scale(.129)).add(dir.scale(stride)).add(0, .033 + max(0, -stride * .42), 0);
            part(s, boot, knee, side, .113, .12, k);
            part(s, knee, joint, side, .12, .117, k);
            Vec3 shoulder = neck.add(out.scale(.37)).add(0, -.025, 0);
            Vec3 elbow = shoulder.subtract(dir.scale(.12 + stride)).add(0, -.34, 0);
            Vec3 hand = elbow.add(dir.scale(.28 - .29 * stride)).add(0, -.16 - stride, 0);
            part(s, elbow, shoulder, side, .13, .137, k);
            part(s, hand, elbow, side, .108, .11, k);
            s.g.star(knee, .13, ICE, k);
            if (t >= 9) continue;
            Vec3 from = s.feet.add(0, .39, 0).add(s.right.scale(sign * .135));
            if (from.distanceToSqr(knee) > 100) continue;
            Vec3 prev = from;
            for (int j = 1; j <= 7; j++) {
                Vec3 q = from.lerp(knee, j / 7.);
                if (j < 7) q = q.add(out.scale(.086 * sin(j * 47. + floor(t))))
                        .add(0, .113 * cos(j * 76. + floor(t)), 0);
                s.g.beam(prev, q, .068, BLUE, k * (1 - t / 9));
                s.g.beam(prev, q, .023, WHITE, k * (1 - t / 9));
                prev = q;
            }
        }
        s.g.pool(p.add(0, .05, 0), .54, BLUE, .64 * k);
    }

    static void roots(ArmorScene s, ArmorState.Pulse pulse) {
        double t = pulse.age(s.now), k = pulse.fade(s.now, 12);
        Vec3 center = pulse.at().subtract(s.eye).add(0, .052, 0);
        Vec3 forward = horizontal(pulse.dir(), s.forward), right = forward.cross(UP);
        // Two small traveling shoots at the heels leave the large ring on the landing block.
        for (int side = -1; side <= 1; side += 2) {
            Vec3 heel = s.feet.add(0, .12, 0).add(s.right.scale(.15 * side)).subtract(s.forward.scale(.146));
            Vec3 sprout = heel.add(s.right.scale(.13 * side)).add(0, .28 * smooth(t / 4), 0);
            double bud = unit((14 - t) / 5);
            if (bud > 0) {
                s.crystal(heel, sprout, s.forward.scale(.052), 0x9effaa, 0x13936f, bud);
                s.g.star(sprout, .089, 0xa6ffaf, bud);
            }
            Vec3 prev = center.add(right.scale(side * .15));
            for (int j = 1; j <= 7; j++) {
                double f = min(j / 7., smooth((t - 1) / 9));
                Vec3 p = center.add(right.scale(side * 3 * f)).add(forward.scale(.114 * sin(f * PI * 4)));
                s.g.beam(prev, p, .056, 0x38ee8d, .75 * k);
                prev = p;
                if (f < j / 7.) break;
            }
        }
        double growth = smooth((t - 1) / 9);
        if (growth <= .01) return;
        int n = s.low ? 24 : 48;
        double radius = 3 * growth;
        Vec3 prev = center.add(radius, 0, 0);
        for (int i = 1; i <= n; i++) {
            double a = i * TURN / n;
            Vec3 out = radial(a);
            Vec3 p = center.add(out.scale(radius - .056 * growth * (i % 2))).add(0, .048 * (i % 2), 0);
            Vec3 thick = UP.scale(.043 * k);
            s.g.quad(prev, p, p.add(thick), prev.add(thick), paint(0x14735f, k));
            s.g.beam(prev, p, .049, 0x56f098, k);
            if (i % 2 == 1) {
                Vec3 tooth = p.add(out.scale(.137 * growth)).add(0, (.19 + .088 * sin(i)) * growth, 0);
                s.crystal(p, tooth, out.cross(UP).scale(.056), 0x9aff97, 0x178563, k);
                if (k < 1 && !s.low) {
                    Vec3 leaf = tooth.add(out.scale(.42 * (1 - k))).add(0, .71 * sin(PI * k), 0);
                    s.crystal(leaf, leaf.add(.11 * sin(t + i), .099, .08 * cos(t + i)),
                            out.scale(.057), 0xb5ff8e, 0x27bf6d, k);
                }
            }
            prev = p;
        }
    }
}
