package dev.twf.finalboss.weapon.bell;

import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.weapon.bell.BellLight.*;
import static java.lang.Math.*;

/** Per-volley wall cutoffs and impact flashes. No stream of projectile transforms. */
final class BellStarArt {
    private final int[] stopped = new int[BellStar.ARMS];
    private final int[] hit = new int[BellStar.ARMS];

    void contact(int data) {
        int tick = data >>> (2 * BellStar.ARMS);
        for (int lane = 0; lane < BellStar.ARMS; lane++) {
            if ((data & (1 << lane)) != 0) stopped[lane] = tick;
            if ((data & (1 << (lane + BellStar.ARMS))) != 0) hit[lane] = tick;
        }
    }

    static void lock(BellLight g, Vec3 base, double age, double alpha) {
        double t = clamp(age / BellSequence.DELAY);
        Vec3 floor = base.add(0, .075, 0);
        g.arc(floor, X, Z, BellArea.RADIUS, 0, 2 * PI, .12, IRIS, alpha * .82, 48);
        g.arc(floor, X, Z, 2.7 - 2.4 * t, 0, 2 * PI, .08, GOLD, alpha * .75, 32);
        double taut = clamp(age / 3.);
        for (int i = 0; i < 4; i++) {
            Vec3 dir = (i % 2 == 0 ? X : Z).scale(i < 2 ? 1 : -1);
            for (int k = 0; k < 7; k++) {
                double u = (k + .5) / 7;
                Vec3 link = floor.add(dir.scale(.24 + u * 2.73))
                        .add(0, (.12 + (1 - taut) * .65) * sin(u * PI), 0);
                Vec3 side = k % 2 == 0 ? dir.cross(UP) : UP;
                Vec3 a = link.subtract(dir.scale(.21)), b = link.add(dir.scale(.21));
                for (int s = -1; s <= 1; s += 2) {
                    Vec3 bend = link.add(side.scale(s * .085));
                    g.beam(a, bend, .065, GOLD, alpha * .8);
                    g.beam(bend, b, .065, SUN, alpha * .78);
                }
            }
            g.star(floor.add(dir.scale(BellArea.RADIUS)), .24, SUN, alpha * taut);
        }
        Vec3 point = floor.add(0, 5 * (1 - t * t), 0);
        spear(g, point, alpha);
        g.beam(point, point.add(0, 4.3 + t * 2.4, 0), .63, IRIS, alpha * .38);
    }

    private static void spear(BellLight g, Vec3 point, double power) {
        double a = power * clamp((point.add(0, 1.3, 0).length() - .38) / 1.7);
        Vec3 edge = point.add(0, 1.5, 0), socket = point.add(0, 1.96, 0), cap = point.add(0, 5.3, 0);
        g.facet(point, edge, 0, .36, ICE, .86 * a);
        g.facet(edge, socket, .36, .13, GOLD, .95 * a);
        g.facet(socket, cap, .13, .08, 0x5b3d8a, a);
        g.facet(socket, socket.add(0, .25, 0), .24, .17, GOLD, a);
        for (int k = 0; k < 4; k++) {
            double theta = k * PI * .5;
            Vec3 side = new Vec3(cos(theta), 0, sin(theta));
            Vec3 corner = edge.add(side.scale(.36));
            g.beam(point, corner, .13, HOT, .86 * a);
            g.beam(corner, socket, .12, SUN, .76 * a);
            g.beam(socket.add(side.scale(.13)), cap.add(side.scale(.08)), .075, IRIS, a * .65);
        }
        g.star(point, .49, HOT, a);
        g.disc(edge, .81, ICE, .49 * a);
    }

    void draw(BellLight g, Vec3 base, double age, double alpha) {
        Vec3 floor = base.add(0, .07, 0);
        double shock = clamp(1 - age / 7) * alpha;
        if (shock > 0) {
            spear(g, floor, shock);
            g.pool(floor, 1.8 + age * .23, BLUE, shock);
            g.arc(floor, X, Z, .28 + .61 * age, 0, 2 * PI, .26, GOLD, shock, 44);
            g.arc(floor, X, Z, .14 + .52 * age, 0, 2 * PI, .14, HOT, shock, 40);
            burst(g, floor, age, alpha, GOLD);
        }
        for (int lane = 0; lane < BellStar.ARMS; lane++) {
            double end = stopped[lane] == 0 ? BellStar.LIFE : stopped[lane] - .5;
            double time = min(end, age);
            double strength = alpha * clamp(time * .54) * clamp(1 - (age - time) / 5);
            Vec3 p = base.add(BellStar.offset(lane, time));
            if (p.dot(g.look) < -4 || strength < .005) continue;
            strength *= clamp((p.length() - .26) / 1.45);
            if (age < end) blade(g, p, BellStar.tangent(lane, time), strength);
            wake(g, base, lane, age, end, strength);
            if (stopped[lane] > 0) burst(g, p, age - end, alpha * .72, IRIS);
            if (hit[lane] > 0) {
                Vec3 q = base.add(BellStar.offset(lane, hit[lane] - .5));
                burst(g, q, age - hit[lane] + .5, alpha, ICE);
            }
        }
    }

    // Folded ice shell: the bright leading ridge projects ahead of two swept-back horns.
    private static void blade(BellLight g, Vec3 p, Vec3 forward, double a) {
        Vec3 side = forward.cross(UP);
        Vec3 previousTop = null, previousBase = null, previousRidge = null;
        int slices = g.simple ? 6 : 12;
        for (int i = 0; i <= slices; i++) {
            double u = i * 2. / slices - 1, arc = 1 - u * u;
            Vec3 rib = p.add(side.scale(u * BellStar.HALF_WIDTH)).subtract(forward.scale(.41 * u * u));
            Vec3 foot = rib.add(0, -BellStar.HALF_HEIGHT * (.33 + .67 * arc), 0);
            Vec3 crest = rib.add(0, BellStar.HALF_HEIGHT * (1.36 * arc - .36), 0);
            Vec3 ridge = rib.add(forward.scale(.18 * arc)).add(0, .24 * arc - .16, 0);
            if (previousTop != null) {
                g.face(previousBase, foot, ridge, previousRidge, BLUE, a * .63);
                g.face(previousRidge, ridge, crest, previousTop, ICE, a * .86);
                g.beam(previousTop, crest, .15, HOT, a);
                g.beam(previousRidge, ridge, .11, ICE, a);
                g.beam(previousBase, foot, .12, IRIS, a * .78);
                if (i % (slices / 2) == 0) g.beam(foot, crest, .09, HOT, a);
            }
            previousTop = crest;
            previousBase = foot;
            previousRidge = ridge;
        }
        g.star(p.add(0, .17, 0), .26, HOT, a);
        g.disc(p, .83, ICE, a * .62);
        g.pool(p.add(0, -.44, 0), .79, ICE, .5 * a);
    }

    // Every sample uses its own instantaneous tangent, including the two outer threads.
    private static void wake(BellLight g, Vec3 base, int lane, double age, double end, double strength) {
        int steps = g.simple ? 5 : 9;
        for (int thread = -1; thread <= 1; thread++) {
            if (g.simple && thread != 0) continue;
            Vec3 prev = null, edge = null;
            double last = 0;
            for (int j = 0; j <= steps; j++) {
                double t = min(end, age) - j * 4.5 / steps;
                double fade = clamp(1 - (age - t) / 4.5);
                if (t < 0 || (fade <= 0 && prev == null)) break;
                Vec3 side = BellStar.tangent(lane, t).cross(UP);
                Vec3 p = base.add(BellStar.offset(lane, t)).add(side.scale(thread * .42 * fade))
                        .add(0, thread == 0 ? .39 * fade : -.21, 0);
                Vec3 width = UP.add(side.scale(.38)).scale(fade * (thread == 0 ? .35 : .18));
                if (prev != null) {
                    g.ribbon(prev, p, edge, width, thread == 0 ? BLUE : IRIS, last * strength, fade * strength);
                    g.beam(prev, p, .12 * last, thread == 0 ? HOT : ICE, fade * strength);
                }
                prev = p;
                edge = width;
                last = fade;
            }
        }
    }

    private static void burst(BellLight g, Vec3 p, double age, double power, int color) {
        if (age < 0 || age >= 5) return;
        double u = age / 5, a = power * (1 - u) * clamp((p.length() - .34) / 1.2);
        g.star(p.add(0, .16, 0), .62 * (1 - u), color, a);
        if (g.simple) return;
        for (int i = 0; i < 9; i++) {
            double angle = i * PI * 2 / 9;
            Vec3 dir = new Vec3(cos(angle), 0, sin(angle));
            Vec3 tip = p.add(dir.scale(sqrt(u) * (1 + .2 * (i % 3))))
                    .add(0, 3.6 * u * (1 - u) * (.38 + .28 * (i % 4)), 0);
            g.beam(tip, tip.subtract(dir.scale(.27 * (1 - u))).add(0, .3 * (2 * u - 1), 0), .12, color, a);
            g.disc(tip, .11, HOT, a);
        }
    }
}
