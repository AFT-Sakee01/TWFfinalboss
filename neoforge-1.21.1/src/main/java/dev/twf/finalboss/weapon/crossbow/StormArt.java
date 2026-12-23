package dev.twf.finalboss.weapon.crossbow;

import dev.twf.finalboss.weapon.RelicRenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** Camera-relative, full-bright crystal facets and depth-tested light. No world light or texture dependency. */
final class StormArt {
    private static final int INK = 0x32204e, INDIGO = 0x6c36bc, IRIS = 0xa455ff,
            LILAC = 0xe2acff, WHITE = 0xfff6ff, BRONZE = 0xaf5923, GOLD = 0xffb532, SUN = 0xffec9e;
    private static final Vec3 UP = new Vec3(0, 1, 0), X = new Vec3(1, 0, 0);
    private static final int DISTANCE = StormNetwork.RANGE * StormNetwork.RANGE;
    private static final class Pass extends RenderType {
        private Pass() {
            super("storm", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, () -> {}, () -> {});
        }
        static final RenderType SOLID = pass("storm_crystal", false);
        static final RenderType LIGHT = pass("storm_light", true);
        private static RenderType pass(String name, boolean additive) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536, false, false,
                    CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(additive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL).setOutputState(RelicRenderTarget.INSTANCE).createCompositeState(false));
        }
    }
    private static final MultiBufferSource.BufferSource FACES = MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    private static final MultiBufferSource.BufferSource LIGHTS = MultiBufferSource.immediate(new ByteBufferBuilder(262144));
    private final VertexConsumer faces = FACES.getBuffer(Pass.SOLID);
    private final VertexConsumer light = LIGHTS.getBuffer(Pass.LIGHT);
    private final Vec3 eye, left, up, look;
    private final Matrix4f pose;
    private final boolean reduced;

    StormArt(Camera camera, PoseStack stack) {
        eye = camera.getPosition();
        left = new Vec3(camera.getLeftVector());
        up = new Vec3(camera.getUpVector());
        look = new Vec3(camera.getLookVector());
        pose = new Matrix4f(stack.last().pose());
        reduced = Minecraft.getInstance().options.particles().get() != ParticleStatus.ALL;
    }

    void finish() {
        FACES.endBatch(Pass.SOLID);
        LIGHTS.endBatch(Pass.LIGHT);
    }

    private boolean detail(Vec3 p) { return !reduced && p.lengthSqr() < 28 * 28; }
    private static double unit(double f) { return max(0, min(1, f)); }
    private static Vec3 radial(double a, double r) { return new Vec3(cos(a) * r, 0, sin(a) * r); }

    private void vertex(VertexConsumer layer, Vec3 p, int color, double energy) {
        layer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (255 * unit(energy)));
    }

    private void facet(Vec3 a, Vec3 b, Vec3 c, int color, double alpha) {
        vertex(faces, a, color, alpha);
        vertex(faces, b, color, alpha);
        vertex(faces, c, color, alpha);
        vertex(faces, a, color, alpha);
    }

    // Split a ribbon along its bright spine. Width and intensity taper at the trailing end.
    private void beam(Vec3 a, Vec3 b, double width, int color, double power, double tail) {
        if (power < .004 || (a.dot(look) < .08 && b.dot(look) < .08)) return;
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1e-8) return;
        Vec3 side = dir.cross(a);
        double near = min(a.length(), b.length());
        side = (side.lengthSqr() < 1e-8 ? left : side.normalize()).scale(min(width, .075 * near));
        power *= unit((near - .23) * 2);
        for (int sign = -1; sign <= 1; sign += 2) {
            vertex(light, a, color, power * tail);
            vertex(light, b, color, power);
            vertex(light, b.add(side.scale(sign)), color, 0);
            vertex(light, a.add(side.scale(sign * (.3 + .7 * tail))), color, 0);
        }
    }

    private void wire(Vec3 a, Vec3 b, double width, int color, double power) {
        beam(a, b, width, color, power * .44, 1);
        beam(a, b, width * .22, WHITE, power, 1);
    }

    private void star(Vec3 p, double r, int color, double power) {
        if (p.dot(look) < .28 || power < .01) return;
        double distance = p.length();
        r = min(r, distance * .12);
        power *= unit((distance - .38) * 1.45);
        Vec3 u = left.scale(r), v = up.scale(r);
        for (int i = 0; i < 4; i++) {
            Vec3 x = i < 2 ? u : u.reverse(), y = i == 0 || i == 3 ? v : v.reverse();
            vertex(light, p, color, power * .74);
            vertex(light, p.add(x), color, 0);
            vertex(light, p.add(x.add(y).scale(.71)), color, 0);
            vertex(light, p.add(y), color, 0);
        }
        beam(p.subtract(u), p.add(u), r * .08, color, power * .55, 1);
        beam(p.subtract(v.scale(.68)), p.add(v.scale(.68)), r * .06, WHITE, power * .68, 1);
    }

    private void ring(Vec3 p, double radius, int color, double power) {
        Vec3 prev = p.add(radius, 0, 0);
        int steps = detail(p) ? 24 : 12;
        for (int i = 1; i <= steps; i++) {
            Vec3 next = p.add(radial(i * 2 * PI / steps, radius));
            beam(prev, next, .045, color, power, 1);
            prev = next;
        }
    }

    /** Diamond section, alternating metal and amethyst facets, four swept vanes behind the collar. */
    private void head(Vec3 tip, Vec3 axis, double size, boolean gold, double power) {
        Vec3 across = axis.cross(abs(axis.y) > .95 ? X : UP).normalize();
        Vec3 normal = axis.cross(across);
        Vec3 root = tip.subtract(axis.scale(.33 * size));
        Vec3 tail = tip.subtract(axis.scale(.86 * size));
        Vec3 collar = tip.subtract(axis.scale(.24 * size));
        Vec3 side = across.scale(.088 * size), rise = normal.scale(.088 * size);
        int tint = gold ? GOLD : IRIS;
        for (int i = 0; i < 4; i++) {
            Vec3 p = collar.add(side), q = collar.add(rise);
            facet(tip, p, q, i == 0 ? WHITE : i == 1 ? tint : gold ? BRONZE : INDIGO, power);
            facet(root, q, p, i % 2 == 0 ? SUN : BRONZE, power);
            if (detail(tip)) {
                Vec3 barb = tail.add(side.scale(1.26));
                facet(tail, barb, root.lerp(tail, .35), i % 2 == 0 ? INDIGO : INK, power);
                beam(barb, root.lerp(tail, .35), .027 * size, GOLD, power * .85, .25);
            }
            Vec3 old = side;
            side = rise;
            rise = old.reverse();
        }
        wire(tail, root, .067 * size, tint, power);
        star(tip, .26 * size, tint, power);
    }

    private Vec3 sample(StormPattern.Flight path, Vec3 muzzle, double time) {
        Vec3 p = muzzle != null && time < 1 ? muzzle.lerp(path.at(1), max(0, time)) : path.at(time);
        return p.subtract(eye);
    }

    void dart(StormPattern.Flight path, Vec3 muzzle, double age, double stop) {
        if (age < path.delay() || age > stop + 3.6) return;
        boolean primary = muzzle != null;
        // Avoid drawing the muzzle beyond a point-blank wall. In that case use the exact eye ray.
        if (primary && stop < 1) muzzle = path.from();
        double t = min(stop, age), elapsed = t - path.delay();
        if (elapsed <= 0) return;
        Vec3 tip = sample(path, muzzle, t);
        if (tip.lengthSqr() > DISTANCE) return;
        double power = unit(1 - (age - stop) / 3.6);
        int color = path.gold() ? GOLD : IRIS;
        Vec3 dir = tip.subtract(sample(path, muzzle, max(path.delay(), t - .16))).normalize();
        double size = primary ? 1.28 : .78;
        double trail = min(elapsed, primary ? 1.42 : 2.35);
        Vec3 last = sample(path, muzzle, t - trail);
        int steps = detail(tip) ? 5 : 2;
        for (int i = 1; i <= steps; i++) {
            double u = i / (double) steps;
            Vec3 next = sample(path, muzzle, t - trail * (1 - u));
            double intensity = power * (.12 + .88 * u);
            beam(last, next, size * (.06 + .15 * u), color, .63 * intensity, (i - 1.) / i);
            beam(last, next, size * .039, path.gold() ? SUN : LILAC, .98 * intensity, (i - 1.) / i);
            last = next;
        }
        if (age <= stop && tip.dot(look) > .48) {
            double length = tip.distanceTo(sample(path, muzzle, path.delay()));
            head(tip, dir, min(size, length), path.gold(), unit((tip.length() - .45) * 2));
        }
    }

    void impact(Vec3 point, double age, boolean ground) {
        Vec3 p = point.subtract(eye);
        if (p.lengthSqr() > DISTANCE || age < 0) return;
        double u = unit(age / (ground ? 9 : 5)), power = (1 - u) * (1 - u);
        if (power < .01) return;
        star(p.add(0, .08, 0), ground ? .9 : .48, ground ? IRIS : GOLD, power);
        if (ground) {
            ring(p.add(0, .038, 0), .12 + .86 * sqrt(u), IRIS, .9 * power);
            wire(p, p.add(0, 1.56 * (1 - u), 0), .15, IRIS, power);
        }
        if (!detail(p)) return;
        // Ballistic splinters disperse above a contact; these have no collision.
        for (int i = 0; i < (ground ? 9 : 5); i++) {
            Vec3 drift = radial(i * 2.4, .42 + .21 * (i % 3)).scale(ground ? 1.25 : .64);
            Vec3 shard = p.add(drift.scale(u)).add(0, .04 + (1.36 + .34 * (i % 4)) * u * (1 - u), 0);
            beam(shard.subtract(drift.scale(.21)).add(0, .18 * (2 * u - 1), 0), shard,
                    .056, i % 2 == 0 ? SUN : LILAC, power, .05);
            star(shard, .085, i % 2 == 0 ? GOLD : IRIS, power);
        }
    }

    void cage(StormPattern pattern, double time, double chargeAge, double pulseAge) {
        double power = pulseAge < 0 ? 1 : unit(1 - pulseAge / 7);
        double charge = chargeAge < 0 ? 0 : unit(chargeAge / StormTiming.FUSE);
        for (int i = 0; i < pattern.pins().size(); i++) {
            Vec3 base = pattern.pins().get(i).subtract(eye);
            if (base.lengthSqr() > DISTANCE) continue;
            Vec3 cap = base.add(0, StormCage.RAIL, 0);
            boolean armed = chargeAge >= 0;
            double beat = .74 + .21 * sin(time * (armed ? .95 : .27) + i * 2.1);
            if (cap.dot(look) > .28) {
                wire(base, cap, .106, IRIS, .73 * power);
                head(cap.add(0, .15, 0), UP, .68, armed, power);
                star(cap, armed ? .34 + charge * .18 : .22, armed ? SUN : LILAC, power * beat);
                ring(base.add(0, .036, 0), armed ? .31 - .15 * charge : .14, armed ? GOLD : IRIS, .8 * power);
                if (pulseAge >= 0) {
                    ring(base.add(0, .045, 0), .19 + .16 * pulseAge, LILAC, power);
                    star(cap, .8, GOLD, power);
                }
            }
            if (!pattern.linked(i)) continue;
            Vec3 next = pattern.pins().get((i + 1) % 3).subtract(eye);
            if (base.dot(look) < 0 && next.dot(look) < 0) continue;
            double rise = armed ? unit((chargeAge + 1) / 5) : 0;
            if (pulseAge >= 0) rise = 1;
            link(base, next, time, rise, charge, pulseAge, power);
        }
    }

    private void link(Vec3 a, Vec3 b, double time, double rise, double charge, double pulse, double fade) {
        double height = .13 + rise * (StormCage.RAIL - .13);
        Vec3 first = a.add(0, height, 0), last = b.add(0, height, 0);
        double length = a.distanceTo(b);
        boolean fine = detail(first.lerp(last, .5));
        double energy = (.42 + .22 * rise + .3 * charge) * fade;
        wire(first, last, .048 + .048 * rise, IRIS, energy);
        int links = max(1, (int) ceil(length / (fine ? .64 : 1.18)));
        Vec3 prev = first;
        for (int n = 1; n <= links; n++) {
            double t = n / (double) links;
            Vec3 center = first.lerp(last, t);
            double wobble = sin(17 * n + time * .84) * (.023 + .05 * rise);
            Vec3 spark = center.add(0, n == links ? 0 : wobble, 0);
            beam(prev, spark, .034, LILAC, energy, 1);
            prev = spark;
            if (n == links) continue;
            if (rise > 0 && (n % 2 == 0 || !fine)) {
                beam(a.lerp(b, t).add(0, .045, 0), center, .048, IRIS, .78 * energy, .55);
            }
            if (fine && length > 1) {
                // Small linked diamonds remain below the target's knees.
                Vec3 l = first.lerp(last, t - .105 / length), r = first.lerp(last, t + .105 / length);
                Vec3 top = center.add(0, .054, 0), bottom = center.add(0, -.054, 0);
                int metal = n % 2 == 0 ? GOLD : LILAC;
                beam(l, top, .024, metal, energy, 1);
                beam(top, r, .024, metal, energy, 1);
                beam(l, bottom, .024, metal, energy, 1);
                beam(bottom, r, .024, metal, energy, 1);
            }
        }
        // Two bright knots chase each other while charging, then sweep the link on release.
        double u = pulse >= 0 ? unit(pulse / 5) : (time * (rise > 0 ? .095 : .037)) % 1;
        for (int side = 0; side < 2; side++) {
            Vec3 start = side == 0 ? first : last, end = side == 0 ? last : first;
            Vec3 tip = start.lerp(end, u);
            beam(start.lerp(end, max(0, u - .24)), tip, pulse >= 0 ? .22 : .083, GOLD, energy, .03);
            star(tip, pulse >= 0 ? .38 : .18, pulse >= 0 ? WHITE : GOLD, energy);
        }
    }
}
