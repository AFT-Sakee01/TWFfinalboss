package dev.twf.finalboss.boss.armor.fx;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.armor.fx.ArmorScene.*;
import static java.lang.Math.*;

final class GuardArt {
    private GuardArt() {}

    // Endpoints of the six primaries from the armor preview. The two tiers
    // flutter out of phase and sit at different depths behind the pauldrons.
    private static final double[] X = {25.6, 29.9, 31.1, 29.1, 25, 21};
    private static final double[] Y = {32.52, 29.75, 25, 19.8, 12.3, 7};
    static final int[] FACE = {ICE, 0xffe997, 0x76c3ff, 0xc299ff, 0xf297ef, SILVER};
    static final int[] SHADE = {0x3568c5, 0xa9763b, 0x3446bb, 0x6e42c4, 0x9244bf, 0x745bb3};

    private static Vec3 orbitPoint(ArmorScene s, double angle) {
        return s.heart.add(s.right.scale(.75 * sin(angle)))
                .subtract(s.front.scale(.58 + .44 * cos(angle))).add(s.up.scale(.23 + .26 * cos(angle)));
    }

    private static Vec3 path(ArmorScene s, int i, double slide, double progress) {
        double u = smooth(progress);
        double angle = (i - 1) * 1.19 + slide;
        Vec3 p = orbitPoint(s, angle).add(s.up.scale(.045 * sin(s.now * .16 + i * 3)));
        // Skirt each shoulder. The high central star curls around the crown.
        double bow = sin(PI * u);
        return p.lerp(s.heart, u).add(s.right.scale((i - 1) * .38 * bow))
                .add(s.up.scale((i == 1 ? .71 : .31) * bow)).add(s.front.scale(.36 * bow));
    }

    static void orbit(ArmorScene s, ArmorState state) {
        double slide = .17 * sin(s.now * .05);
        Vec3 last = orbitPoint(s, -1.52);
        for (int i = 1; i <= 18; i++) {
            Vec3 next = orbitPoint(s, 1.52 * (i / 9. - 1));
            s.g.beam(last, next, .012, i % 3 == 0 ? SILVER : GOLD, .35);
            if (i % 3 == 0) s.g.beam(next, next.add(s.up.scale(.048)), .016, GOLD, .71);
            last = next;
        }
        for (int i = 0; i < state.stars; i++) {
            Vec3 p = path(s, i, slide, 0);
            double flash = state.pick.live(s.now) && i == state.stars - 1 ? state.pick.fade(s.now, 10) : 0;
            gem(s, p, i, 1 + .4 * flash, 1);
            if (!s.low && flash > 0)
                s.trail(p, p.subtract(s.up.scale(.56 * flash)), .105, STARS[i], VIOLET, flash);
        }
    }

    private static void gem(ArmorScene s, Vec3 p, int i, double size, double k) {
        double roll = s.now * .086 + i * 2;
        Vec3 side = s.right.scale(cos(roll)).add(s.front.scale(sin(roll)));
        Vec3 tip = p.add(s.up.scale(.135 * size));
        s.crystal(p.subtract(s.up.scale(.105 * size)), tip, side.scale(.071 * size),
                STARS[i], i == 1 ? BLUE : VIOLET, k);
        s.g.star(p, size * .128, STARS[i], .8 * k);
        s.g.disc(tip, size * .06, WHITE, k);
    }

    static void open(ArmorScene s, ArmorState.Pulse pulse) {
        double age = pulse.age(s.now);
        if (!s.first && age < 9) {
            for (int i = 0; i < 3; i++) {
                double t = (age - .48 * i) / 6;
                if (t > 1.28) continue;
                double slide = .17 * sin(pulse.start() * .05);
                Vec3 p = path(s, i, slide, t);
                if (t < 1) gem(s, p, i, 1 - .57 * smooth(t), 1);
                for (int j = 1; j <= (s.low ? 3 : 7); j++) {
                    Vec3 q = path(s, i, slide, t - j * (s.low ? .11 : .054));
                    double fade = unit((1.28 - t) * 4) * (1 - j * (s.low ? .23 : .115));
                    s.g.beam(p, q, .077 * fade, STARS[i], .86 * fade);
                    s.g.beam(p, q, .023 * fade, WHITE, fade);
                    p = q;
                }
            }
        }
        if (!s.first) {
            double flash = exp(-.41 * abs(age - 7));
            PieceArt.seam(s, 0, smooth(age / 7), .41 + .43 * flash);
            s.g.star(s.heart, .069 + .19 * flash, GOLD, .23 + .69 * flash);
        }
        double spread = smooth((age - 2) / 6);
        if (spread <= .01) return;
        wings(s, s.heart.subtract(s.front.scale(.53)), s.right, s.up, s.front, spread, null, 0);
        dial(s, s.feet.add(0, .045, 0), s.forward, spread, 0);
    }

    /** The folding links turn toward their own world-space shot. They fade at
     * the socket while the tip already travels at the fixed server speed. */
    static void wings(ArmorScene s, Vec3 back, Vec3 right, Vec3 up, Vec3 front,
                      double spread, ArmorState.Flight flight, double fold) {
        var g = s.g;
        double k = spread * (1 - fold);
        if (k < .025) return;
        for (int side = -1; side <= 1; side += 2) {
            Vec3 outer = right.scale(side);
            for (int j = 5; j >= 0; j--) {
                boolean lower = j >= 3;
                double base = 20 - j * .64;
                double sweep = .27 + (lower ? .20 : .06) + .036 * cos(s.now * .15 - j);
                double rise = (Y[j] - base) / 16 + .064 * sin(s.now * .19 - .62 * j);
                Vec3 root = back.add(outer.scale(.205)).add(up.scale((base - 18.5) / 16));
                Vec3 ray = outer.scale((X[j] - 4) / 16 * (s.first ? .71 : 1))
                        .add(up.scale(rise)).subtract(front.scale(sweep + .42 * (1 - spread)));
                Vec3 width = up.scale(.105 + .022 * sin(.7 * j)).subtract(outer.scale(.055 * rise));
                if (flight != null) {
                    int lane = side > 0 ? j : 11 - j;
                    Vec3 launch = flight.axis[lane];
                    root = root.lerp(flight.origin.subtract(s.eye), fold);
                    ray = ray.lerp(launch.scale(.68), fold);
                    width = width.scale(cos(fold * PI)).add(front.scale(.11 * sin(fold * PI)));
                }
                Vec3 tip = root.add(ray.scale(spread));
                if (s.first && (tip.dot(s.look) > .35 * tip.length() || root.dot(s.look) > 0)) continue;
                Vec3 belly = root.lerp(tip, .43);
                Vec3 ridge = root.lerp(tip, .61).add(front.scale(.056 * k));
                Vec3 high = belly.add(width.scale(k)), low = belly.subtract(width.scale(k));
                Vec3 hook = low.lerp(tip, .39).subtract(width.scale(.36 * k));
                int c = FACE[j], edge = lower ? SILVER : GOLD;
                double light = k * (s.first ? .32 : 1) * s.near(belly);
                g.quad(root, high, tip, ridge, paint(c, .72 * light));
                g.quad(root, ridge, hook, low, paint(SHADE[j], .92 * light));
                g.quad(ridge, tip, hook, hook, paint(c, .66 * light));
                g.quad(root, high, high.lerp(tip, .74), high.lerp(belly, .23), paint(edge, .91 * light));
                g.beam(root, ridge, .034, edge, .77 * light);
                g.beam(ridge, tip, .027, WHITE, .84 * light);
                g.beam(low, hook, .021, c, .72 * light);
                g.star(tip, .073, c, light);
                if (!s.low && !s.first) {
                    g.disc(belly, .34, c, .17 * light);
                    double u = (s.now * .045 + j * .17) % 1;
                    g.star(high.lerp(tip, u), .062, WHITE, light * sin(PI * u));
                    s.trail(tip, root, .084, c, SHADE[j], .25 * light);
                }
            }
        }
    }

    static void dial(ArmorScene s, Vec3 feet, Vec3 first, double k, double fold) {
        double radius = 1.16 * k + .21 * fold;
        double fade = 1 - fold;
        if (radius < .05 || fade <= 0) return;
        double a = atan2(first.z, first.x);
        if (fold == 0) {
            s.g.ring(feet, radius, .038, GOLD, .69 * k);
            if (!s.low) s.g.ring(feet, radius * .83, .029, VIOLET, k * .75);
        }
        for (int i = 0; i < 12; i++) {
            double angle = a + i * PI / 6;
            Vec3 outer = feet.add(radial(angle).scale(radius));
            double light = k * (i < 6 ? fade : fade * fade * fade);
            if (fold > 0) {
                Vec3 next = feet.add(radial(angle + PI / 6).scale(radius));
                s.g.beam(outer, next, .045, GOLD, light);
            }
            s.g.beam(outer, outer.lerp(feet, i % 3 == 0 ? .29 : .17), .043, WHITE, light);
            s.g.pool(outer, .14, i % 3 == 0 ? GOLD : ICE, light);
        }
    }

    static void shield(ArmorScene s, ArmorState state) {
        boolean breaking = state.fracture.live(s.now);
        var pulse = breaking ? state.fracture : state.ward;
        double age = pulse.age(s.now);
        double fraction = state.strength / 600.;
        double fade = breaking ? pulse.fade(s.now, pulse.life()) : .55 + .45 * fraction;
        double r = 1.08 + (breaking ? (1 - fade) * .27 : .048 * exp(-age * .44));
        Vec3 center = s.waist;
        // Curved meridians and sparse panels form a transparent shell in world
        // space. Inside it, keep only the lower arc and break sparks below aim.
        int steps = s.low ? 12 : 24;
        for (int i = 0; i < steps; i++) {
            double a = TURN * i / steps + s.now * .019;
            Vec3 n = radial(a), next = radial(a + TURN / steps);
            double lift = .13 * sin(3 * a + s.now * .08);
            Vec3 p = center.add(n.scale(.91 * r)).add(0, lift - .32, 0);
            Vec3 q = center.add(next.scale(.91 * r)).add(0, .13 * sin(3 * (a + TURN / steps) + s.now * .08) - .32, 0);
            double k = fade * (s.first ? .3 : 1);
            if (s.first && p.dot(s.look) > .77 * p.length()) continue;
            if (!breaking || i % 2 == 0) s.g.beam(p, q, .027, ICE, .7 * k);
            if (!s.first && !s.low && !breaking) {
                s.g.quad(p, q, center.add(next.scale(r)), center.add(n.scale(r)), paint(ICE, .067 * k));
            }
            if (i % (steps / 6) != 0) continue;
            if (breaking) {
                Vec3 v = n.scale(.057).add(0, .043 + .048 * cos(i * 4.), 0);
                Vec3 point = p.add(v.scale(age)).add(0, -.008 * age * age, 0);
                s.crystal(point, point.add(v.scale(1.45)), n.cross(UP).scale(.055), ICE, VIOLET, fade);
                s.g.star(point, state.shattered ? .166 : .077, ICE, fade);
            } else if (!s.first) {
                Vec3 last = center.add(0, r, 0);
                // Keep the helmet and bell readable as a meridian passes the viewer.
                double facing = n.dot(center.normalize());
                double edge = .07 + .35 * smooth((facing + .93) / .7);
                for (int j = 1; j <= 8; j++) {
                    double u = j * PI / 8;
                    Vec3 node = center.add(n.scale(r * sin(u))).add(0, r * cos(u), 0);
                    s.g.beam(last, node, .019, j < 5 ? SILVER : LILAC, edge * k);
                    last = node;
                }
                s.g.star(p, .088, i % 3 == 0 ? GOLD : ICE, k);
            }
        }
    }
}
