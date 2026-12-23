package dev.twf.finalboss.weapon.lance;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Analytic, camera-relative geometry. No world reads or particle simulation. */
final class LanceArt {
    @FunctionalInterface
    interface Sink {
        void vertex(boolean glow, Vec3 pos, int argb);
    }

    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int WHITE = 0xfff9cb, GOLD = 0xffbe36, FIRE = 0xff611b, BLUE = 0x778aff;
    private final Vec3 left, up;
    private final Sink sink;
    private boolean reduced;

    LanceArt(Vec3 left, Vec3 up, Sink sink) {
        this.left = left;
        this.up = up;
        this.sink = sink;
    }

    void draw(Vec3 center, double age, double[] stops, Vec3 pin, boolean reduced) {
        this.reduced = reduced;
        Vec3 floor = center.add(0, .052, 0);
        if (stops == null) {
            // Do not show a detonation without the server's impact message.
            age = min(age, LanceRules.IMPACT);
            seal(floor, age);
            if (pin != null) {
                double size = .56 + .10 * sin(age);
                beam(pin.add(0, -size, 0), pin.add(0, size, 0), .057, WHITE, .95);
                star(pin, .32, GOLD, .88);
            }
            double fall = unit((age - 33) / 7);
            if (age > 30) spear(floor.add(0, 6.25 * (1 - fall * fall), 0), age, unit((age - 30) / 4));
            return;
        }
        if (age < 8) spear(floor.add(0, -.38 * unit(age), 0), age + 40, unit((8 - age) / 5));
        if (age < 13) impact(floor, age);
        for (int i = 0; i < LanceWave.LANES; i++) blade(floor, i, age, stops[i]);
    }

    private void seal(Vec3 c, double age) {
        double f = min(1, age / LanceRules.PIN_START);
        double flash = max(0, 1 - abs(age - LanceRules.PIN_START) / 5);
        double closing = LanceRules.OUTER - (LanceRules.OUTER - LanceRules.INNER) * f * f;
        ring(c, LanceRules.OUTER, .067, GOLD, .65);
        ring(c, LanceRules.INNER, .065 + .10 * flash, WHITE, .64 + .33 * flash);
        if (f < 1) ring(c, closing, .12, FIRE, .81);
        // Twelve clock marks. The four long, forked markers predict the travelling blades.
        for (int i = 0; i < 12; i++) {
            Vec3 d = radial(i * PI / 6);
            boolean arm = i % 3 == 0;
            Vec3 tip = c.add(d.scale(2.48));
            taper(tip, c.add(d.scale(arm ? 2.03 : 2.3)), .084, arm ? WHITE : GOLD, .93);
            if (!arm) continue;
            for (int j = -1; j <= 1; j += 2) {
                taper(tip, c.add(d.scale(2.28)).add(d.cross(UP).scale(.16 * j)), .074, GOLD, .92);
            }
            Vec3 spark = c.add(radial(i * PI / 6 + age * .10).scale(closing));
            star(spark, .12 + .083 * flash, WHITE, .89);
        }
        // Bell outline with an oscillating clapper.
        Vec3 prev = c.add(-.52, 0, .36);
        for (int i = 0; i <= 12; i++) {
            double a = PI * i / 12;
            Vec3 p = c.add(-.37 * cos(a), 0, .08 - .57 * sin(a));
            beam(prev, p, .057, GOLD, .84);
            prev = p;
        }
        beam(prev, c.add(.52, 0, .36), .057, GOLD, .84);
        beam(c.add(-.52, 0, .36), c.add(.52, 0, .36), .062, WHITE, .79);
        star(c.add(.17 * sin(.4 * age) * (1 - f), 0, .5), .13 + flash * .19, GOLD, 1);
    }

    // A fluted, six-sided lance with a flared bell guard and a curling indigo pennant.
    private void spear(Vec3 point, double time, double power) {
        double distance = point.horizontalDistance();
        power *= unit((distance - .24) / 1.4) * (.38 + .62 * unit((distance - 1.5) / 4.4));
        if (power <= .01) return;
        double spin = .14 * min(time, 40);
        Vec3 collar = point.add(0, 1.52, 0);
        Vec3 end = point.add(0, 4.98, 0);
        Vec3 guard = point.add(0, 3.8, 0), mouth = guard.add(0, .55, 0);
        for (int i = 0; i < 6; i++) {
            Vec3 a = radial(spin + i * PI / 3), b = radial(spin + (i + 1) * PI / 3);
            Vec3 lip = collar.add(a.scale(.34)), next = collar.add(b.scale(.34));
            face(point, lip, next, point, i % 2 == 0 ? 0xffdf72 : 0xe87416, .75 * power);
            beam(point, lip, .047, i % 2 == 0 ? WHITE : GOLD, .91 * power);
            beam(lip, next, .078, WHITE, .82 * power);
            face(collar.add(a.scale(.115)), end.add(a.scale(.115)),
                    end.add(b.scale(.115)), collar.add(b.scale(.115)), i % 2 == 0 ? 0x443579 : 0x17102c, .83 * power);
            Vec3 lo = mouth.add(a.scale(.49)), hi = mouth.add(b.scale(.49));
            face(guard.add(a.scale(.15)), lo, hi, guard.add(b.scale(.15)),
                    i % 2 == 0 ? GOLD : 0xc45718, .61 * power);
            beam(lo, hi, .115, GOLD, power);
            Vec3 cap = end.add(0, .36, 0);
            face(end.add(a.scale(.19)), end.add(b.scale(.19)), cap, cap, GOLD, power);
            beam(end.add(a.scale(.19)), cap, .038, WHITE, .87 * power);
        }
        beam(point, end, .092, WHITE, power);
        beam(point, end, .36, FIRE, .3 * power);
        for (int i = 0; i < 4; i++) {
            ring(collar.add(0, .15 + i * .69, 0), .17, .056, GOLD, .89 * power);
        }
        star(point, .49, GOLD, power);
        star(collar, .38, WHITE, .75 * power);
        if (reduced) return;
        Vec3 last = point.add(0, 3.84, 0);
        for (int j = 1; j <= 10; j++) {
            double u = j / 10.;
            Vec3 p = point.add(radial(spin - 2.6 * u).scale(.14 + .96 * u))
                    .add(0, 3.84 + 1.25 * u + .13 * sin(5 * u + time * .48), 0);
            Vec3 width = up.scale(.12);
            face(last.subtract(width), p.subtract(width), p.add(width), last.add(width), 0x312bb0, power);
            stroke(last, p, up.scale(.20), up.scale(.20), BLUE, .8 * power, .77 * power);
            beam(last.add(width), p.add(width), .045, BLUE, power);
            last = p;
        }
        if (time < 40) {
            for (int i = 0; i < 3; i++) {
                Vec3 d = radial(spin + 2 * i);
                taper(collar.add(d.scale(.30)), end.add(d.scale(.54)).add(0, 1, 0), .084, GOLD, .82 * power);
            }
        }
    }

    private void impact(Vec3 c, double t) {
        double flash = pow(unit(1 - t / 5), 2);
        double fade = unit((13 - t) / 7);
        double radius = .24 + (LanceRules.OUTER - .24) * (1 - pow(unit(1 - t / 7), 2));
        ring(c, radius, .22 * fade, GOLD, fade);
        ring(c.add(0, .036, 0), radius * .92, .083 * fade, WHITE, .97 * fade);
        star(c.add(0, .31, 0), .86, GOLD, flash);
        for (int i = 0; i < (reduced ? 8 : 20); i++) {
            Vec3 d = radial(i * 2 * PI / (reduced ? 8 : 20));
            Vec3 w = d.cross(UP).scale(.085);
            Vec3 base = c.add(d.scale(radius));
            Vec3 top = base.add(d.scale(.13)).add(0, (.24 + .35 * (i % 3)) * fade, 0);
            face(base.add(w), base.subtract(w), top, top, GOLD, .60 * fade);
            taper(base, top, .13 * fade, WHITE, .86 * fade);
            if (reduced) continue;
            // Fixed angular sequence and ballistic heights keep each ember stable as the camera moves.
            double life = 6 + i % 7;
            if (t >= life) continue;
            double u = t / life;
            Vec3 dir = radial(i * 2.39996);
            Vec3 pos = c.add(dir.scale(.22 + t * (.125 + .047 * (i % 4)))).add(0, .045 * t * (life - t), 0);
            Vec3 tail = pos.add(dir.scale(-.22)).add(0, .045 * (2 * t - life), 0);
            taper(pos, tail, .095, GOLD, 1 - u);
            if (i % 3 == 0) star(pos, .16, WHITE, 1 - u);
            else {
                Vec3 side = dir.cross(UP).scale(.085 * (1 - u));
                Vec3 roll = dir.scale(cos(t) * .10).add(0, sin(t) * .1, 0);
                face(pos.add(roll), pos.add(side), pos.subtract(roll), pos.subtract(side), 0xfe9a38, 1 - u);
            }
        }
    }

    private void blade(Vec3 c, int lane, double age, double stop) {
        double endTime = stop / LanceWave.SPEED;
        double after = age - endTime;
        if (stop <= .01 || after >= 5) return;
        Vec3 dir = LanceWave.direction(lane), side = dir.cross(UP);
        double travel = min(stop, LanceWave.distance(age));
        Vec3 p = c.add(dir.scale(travel));
        double near = unit((p.length() - .84) / 2.8);
        double power = unit(.15 + age * .56) * unit(1 - after / 2.3) * near;
        // Hook the wings backwards. The brightest crest never extends beyond the tested front.
        int n = reduced ? 3 : 6;
        Vec3 prev = null, heel = null;
        for (int j = -n; j <= n && power > .01; j++) {
            double u = (double) j / n, arc = 1 - u * u;
            Vec3 foot = p.add(side.scale(u * LanceWave.HALF)).add(dir.scale(-min(travel, .36 * u * u)));
            Vec3 crest = foot.add(0, (.14 + .74 * arc) * unit(1 - after / 2.3), 0);
            Vec3 back = p.add(dir.scale(-min(travel, .92))).add(0, .13, 0);
            if (prev != null) {
                face(heel, foot, crest, prev, 0xff9d25, power * .79);
                face(back, prev, crest, back, FIRE, power * .45);
                beam(prev, crest, .097, WHITE, power);
                beam(heel, foot, .078, GOLD, power);
                if (j % 3 == 0) taper(crest, foot, .074, WHITE, power);
            }
            prev = crest;
            heel = foot;
        }
        star(p.add(0, .48, 0), .36, WHITE, power);
        // A short history of the same path. At contact the tail catches up and burns away.
        for (int k = reduced ? 0 : -1; k <= (reduced ? 0 : 1); k++) {
            Vec3 last = null;
            double prevFade = 0;
            for (int j = 0; j <= 8; j++) {
                double sample = min(age, endTime) - j * .50;
                double weight = unit(1 - (age - sample) / 4);
                if (sample < 0 || weight <= 0) break;
                Vec3 v = c.add(dir.scale(LanceWave.distance(sample)))
                        .add(side.scale(k * .36 * weight)).add(0, .08 + weight * (k == 0 ? .62 : .18), 0);
                if (last != null) {
                    stroke(last, v, UP.scale(.39 * prevFade), UP.scale(.39 * weight),
                            FIRE, .74 * prevFade, .74 * weight);
                    beam(last, v, .075 * weight, k == 0 ? WHITE : GOLD, .92 * weight);
                }
                last = v;
                prevFade = weight;
            }
        }
        if (after >= 0 && stop < LanceWave.RANGE - LanceWave.EPS) {
            // Deflected fragments stay on the near side of the wall.
            double f = after / 5;
            for (int i = -2; i <= 2; i++) {
                Vec3 q = p.add(dir.scale(-.56 * f)).add(side.scale(i * .34 * f))
                        .add(0, .16 + 3.5 * f * (1 - f) / (1 + abs(i)), 0);
                taper(q, q.add(dir.scale(.42 * f)).add(0, -.15, 0), .079, GOLD, 1 - f);
            }
            star(p.add(0, .38, 0), .41, GOLD, 1 - f);
        }
    }

    private static double unit(double x) {
        return min(1, max(0, x));
    }

    private static Vec3 radial(double angle) {
        return new Vec3(cos(angle), 0, sin(angle));
    }

    private static int ink(int rgb, double alpha) {
        return ((int) (unit(alpha) * 255) << 24) | rgb;
    }

    private void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, double power) {
        int color = ink(rgb, power * unit((a.length() - .32) * 1.6));
        sink.vertex(false, a, color);
        sink.vertex(false, b, color);
        sink.vertex(false, c, color);
        sink.vertex(false, d, color);
    }

    private void ring(Vec3 c, double radius, double width, int rgb, double power) {
        int steps = reduced ? 24 : 48;
        Vec3 last = radial(0);
        for (int i = 1; i <= steps; i++) {
            Vec3 d = radial(i * 2 * PI / steps);
            Vec3 a = c.add(last.scale(radius)), b = c.add(d.scale(radius));
            stroke(a, b, last.scale(width), d.scale(width), rgb, power, power);
            if (!reduced) stroke(a, b, last.scale(width * 2.45), d.scale(width * 2.45),
                    FIRE, .26 * power, .26 * power);
            last = d;
        }
    }

    private void star(Vec3 p, double radius, int rgb, double power) {
        if (power < .01 || p.lengthSqr() < .25) return;
        double r = min(radius, p.length() * .11);
        Vec3 h = left.scale(r), v = up.scale(r);
        for (int i = -1; i <= 1; i += 2) {
            Vec3 x = p.add(h.scale(i)), y = p.add(v.scale(i));
            stroke(p, y, h.scale(.8), h.scale(.44), GOLD, .58 * power, 0);
            stroke(p, x, v.scale(.105), Vec3.ZERO, rgb, power, 0);
            stroke(p, y, h.scale(.08), Vec3.ZERO, WHITE, power, 0);
        }
    }

    private void taper(Vec3 a, Vec3 b, double width, int rgb, double power) {
        Vec3 side = b.subtract(a).cross(a).normalize();
        if (side.lengthSqr() < .1) side = left;
        double r = min(width, a.length() * .08);
        stroke(a, b, side.scale(r * .69), Vec3.ZERO, rgb, power, 0);
        if (!reduced) stroke(a, b, side.scale(r * 1.78), side.scale(r * .35), GOLD, .42 * power, 0);
    }

    private void beam(Vec3 a, Vec3 b, double width, int rgb, double power) {
        if (power < .01 || width < .001) return;
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1e-8) return;
        Vec3 side = d.cross(a).normalize();
        if (side.lengthSqr() < .1) side = left;
        double r = min(width, min(a.length(), b.length()) * .075);
        Vec3 hot = side.scale(r * .48);
        stroke(a, b, hot, hot, rgb, power, power);
        if (!reduced) {
            Vec3 halo = side.scale(r * 1.9);
            stroke(a, b, halo, halo, rgb == BLUE ? BLUE : GOLD, .35 * power, .35 * power);
        }
    }

    private void stroke(Vec3 a, Vec3 b, Vec3 da, Vec3 db, int rgb, double aPower, double bPower) {
        int ca = ink(rgb, aPower * unit(a.length() - .36));
        int cb = ink(rgb, bPower * unit(b.length() - .36));
        if ((ca | cb) >>> 24 == 0) return;
        sink.vertex(true, a, ca);
        sink.vertex(true, b, cb);
        sink.vertex(true, b.add(db), rgb);
        sink.vertex(true, a.add(da), rgb);
        sink.vertex(true, a, ca);
        sink.vertex(true, b, cb);
        sink.vertex(true, b.subtract(db), rgb);
        sink.vertex(true, a.subtract(da), rgb);
    }
}
