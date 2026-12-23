package dev.twf.finalboss.weapon.shield;

import dev.twf.finalboss.weapon.shield.BucklerClient.Burst;
import dev.twf.finalboss.weapon.shield.BucklerClient.Flare;
import dev.twf.finalboss.weapon.shield.BucklerClient.Volley;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.weapon.shield.BucklerRender.*;
import static java.lang.Math.*;

/** Banked, double-bevel crescents. The fading wake only samples already travelled positions. */
final class MoonArt {
    static void draw(MirrorLight g, Volley volley, double age) {
        if (age < 0 || volley.fan.origin.distanceToSqr(g.eye) > 54 * 54) return;
        for (int lane = 0; lane < MoonFan.COUNT; lane++) {
            double end = volley.end[lane];
            if (age > end + 3 || end == 0) continue;
            MoonFan fan = volley.fan;
            double t = min(age, end);
            Vec3 p = fan.position(lane, t).subtract(g.eye);
            double power = g.visibility(p) * min(1, 1 + (end - age) / 3);
            if (power < .005) continue;
            Vec3 direction = fan.position(lane, min(end, t + .1)).subtract(fan.position(lane, max(0, t - .1))).normalize();
            Vec3 side = direction.cross(fan.up).normalize();
            double tilt = (lane - 2) * .22 + .12 * sin(t * .55);
            Vec3 wing = side.scale(cos(tilt)).add(fan.up.scale(sin(tilt)));
            Vec3 crest = wing.cross(direction);
            boolean sparse = g.sparse || p.lengthSqr() > 24 * 24;
            int hue = lane % 2 == 0 ? SILVER : GOLD;
            if (age < end) {
                blade(g, p, direction, wing, crest, hue, power, sparse);
            }
            // Fade the last short arc after the leading edge has already vanished at the wall.
            int strands = sparse ? 1 : 3;
            for (int strip = 0; strip < strands; strip++) {
                int sign = strip == 0 ? 0 : strip == 1 ? -1 : 1;
                Vec3 previous = null;
                for (int j = 0; j <= 6; j++) {
                    double sample = t - j * .52;
                    if (sample < 0) break;
                    double f = 1 - j / 6.;
                    Vec3 point = fan.position(lane, sample).subtract(g.eye)
                            .add(wing.scale(sign * f * .31)).add(direction.scale(-.2 * abs(sign) * f));
                    if (previous != null && point.lengthSqr() > 1) {
                        double w = sign == 0 ? .115 : .069;
                        double strength = power * (sign == 0 ? .66 : .48);
                        g.taper(previous, point, w * (f + 1. / 6), w * f, sign == 0 ? hue : 0x827aff,
                                strength * (f + 1. / 6), strength * f);
                    }
                    previous = point;
                }
            }
        }
    }

    private static void blade(MirrorLight g, Vec3 p, Vec3 axis, Vec3 side, Vec3 up,
                              int hue, double alpha, boolean sparse) {
        Vec3 edge = null, ridge = null, heel = null, bottom = null;
        int segments = sparse ? 6 : 12;
        int shade = hue == GOLD ? 0xd2692a : 0x584bc3;
        for (int j = 0; j <= segments; j++) {
            double u = 2. * j / segments - 1, arc = 1 - u * u;
            Vec3 tip = p.add(side.scale(MoonFan.RADIUS * u))
                    .add(axis.scale(-.32 * u * u)).add(up.scale(.095 * u * u));
            Vec3 top = tip.subtract(axis.scale(.114 * arc)).add(up.scale(.082 * arc));
            Vec3 low = tip.subtract(axis.scale(.114 * arc)).subtract(up.scale(.082 * arc));
            Vec3 back = tip.subtract(axis.scale(.22 * arc));
            if (edge != null) {
                g.facet(edge, tip, top, ridge, PEARL, .93 * alpha);
                g.facet(edge, tip, low, bottom, hue, .9 * alpha);
                g.facet(ridge, top, back, heel, hue, .74 * alpha);
                g.facet(bottom, low, back, heel, shade, .86 * alpha);
                g.beam(edge, tip, .096, hue, alpha);
                g.beam(heel, back, .043, shade, .68 * alpha);
            }
            edge = tip;
            ridge = top;
            heel = back;
            bottom = low;
        }
        g.halo(p, .59, hue, .42 * alpha);
        g.cross(p, .126, PEARL, .9 * alpha);
    }

    static void burst(MirrorLight g, Burst burst, double age) {
        if (age < 0 || age >= 7) return;
        Vec3 p = burst.pos().subtract(g.eye);
        double fade = g.visibility(p) * (1 - age / 7);
        if (fade < .01) return;
        boolean catchOnly = burst.kind() == Flare.CATCH;
        boolean perfect = burst.kind() == Flare.PERFECT;
        int tint = switch (burst.kind()) {
            case HIT, TURN -> GOLD;
            case CATCH -> 0x89a0c7;
            case PERFECT, CUT -> SILVER;
        };
        double radius = (catchOnly ? .26 : perfect ? .86 : .51) * (1 - pow(1 - age / 7, 3));
        if (!catchOnly) g.cross(p, perfect ? .54 : .28, tint, 1.55 * fade);
        // Plain catches close inward. Only a successful reflection bursts out of the mirror.
        int n = g.sparse ? 6 : perfect ? 14 : 9;
        for (int i = 0; i < n; i++) {
            double a = (2. * PI * i / n) + age * .08;
            Vec3 axis = g.left.scale(cos(a)).add(g.up.scale(sin(a))).add(g.look.scale(.44 * sin(i * 5.4)));
            double length = catchOnly ? .32 - radius : radius * (.91 + .23 * sin(i * 21.73));
            Vec3 tip = p.add(axis.scale(length));
            Vec3 tail = p.add(axis.scale(length * .58));
            g.taper(tip, tail, .059, .007, perfect && i % 2 == 0 ? GOLD : tint, fade, .1 * fade);
        }
    }
}
