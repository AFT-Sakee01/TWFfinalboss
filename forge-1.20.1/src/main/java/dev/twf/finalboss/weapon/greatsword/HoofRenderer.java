package dev.twf.finalboss.weapon.greatsword;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.weapon.greatsword.HoofLight.clamp;
import static java.lang.Math.*;

/** Client-only translucent, depth-tested geometry. The horse never exists as an entity. */
final class HoofRenderer {
    private static final int GOLD = 0xB8FFB234;
    private static final int LIGHT = 0xEFFFF1AC;
    private static final int BRONZE = 0xB8AC521F;
    private static final int SHADOW = 0xC04A2741;
    private static final int CORE = 0xfff4cb, AMBER = 0xffa22c, AZURE = 0x395cff, ICE = 0x76ecff;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private final PoseStack poses;
    private final VertexConsumer vertices;
    private final Vec3 camera;
    private final HoofLight light;
    private final double time;
    private double opacity;

    HoofRenderer(PoseStack poses, HoofLight light, double time) {
        this.poses = poses;
        this.light = light;
        this.vertices = light.body;
        this.camera = light.eye;
        this.time = time;
    }

    void draw(HoofRoute route, double remaining, boolean returning, long[] prints) {
        if (route.last().distanceToSqr(camera) > 62 * 62) return;
        for (int i = 1; i <= remaining * 2 + 1e-7; i++) {
            double d = i * .5;
            boolean mark = i % 8 == 0;
            Vec3 p = route.at(d).subtract(camera).add(0, .025, 0);
            double live = light.fade(p);
            if (live <= 0 || (!mark && i % 2 != 0 && (light.minimal || p.lengthSqr() > 24 * 24))) continue;
            double age = max(0, time - prints[i]);
            double flare = returning ? clamp(1 - (remaining - d) * .75) : clamp(1 - age / 6);
            opacity = live * (.65 + flare * .35);
            Vec3 direction = route.homeward(d);
            place(p, direction);
            float scale = (float) ((mark ? 1.4 : .88) + flare * .24);
            poses.scale(scale, scale, scale);
            footprint(-0.16F);
            footprint(0.16F);
            poses.popPose();
            Vec3 across = direction.cross(UP);
            Vec3 width = across.scale(mark ? .58 : .35);
            double power = live * ((mark ? .55 : .12) + .62 * flare);
            light.stroke(p.subtract(direction.scale(.15)), p.add(direction.scale(.15)),
                    width, width, AZURE, AMBER, power, power);
            if (mark) {
                ring(p, .41 + .09 * flare, .055, AMBER, live * .82);
                light.star(p.add(0, .08 + .12 * flare, 0), .28 + .43 * flare, CORE, live);
            }
        }
        if (returning && remaining > 0) {
            Vec3 p = route.at(remaining).subtract(camera).add(0, .025, 0);
            opacity = light.fade(p.add(0, 1.33, 0));
            Vec3 facing = route.homeward(remaining);
            if (opacity > .01) {
                place(p, facing);
                rider((float) (route.length() - remaining));
                poses.popPose();
                light.star(p.add(facing.scale(1.02)).add(0, 1.65, 0), .48, CORE, opacity);
                light.star(p.add(facing.scale(.20)).add(0, 2.02, 0), .33, ICE, opacity);
                Vec3 edge = facing.cross(UP).scale(.45);
                light.stroke(p.add(0,.06,0), p.add(facing.scale(.58)).add(0,.09,0),
                        edge, edge.scale(1.4), ICE, AMBER, opacity, opacity);
            }
            cloak(route, remaining);
        }
    }

    private void place(Vec3 p, Vec3 forward) {
        poses.pushPose();
        poses.translate(p.x, p.y, p.z);
        poses.mulPose(Axis.YP.rotation((float) atan2(-forward.z, forward.x)));
    }

    // Samples stay on already travelled sections of the route, even during a hairpin turn.
    private void cloak(HoofRoute route, double d) {
        int steps = light.minimal ? 7 : light.detailed ? 18 : 12;
        double length = min(3.6, route.length() - d);
        if (length < .04) return;
        Vec3 previous = null, oldEdge = null, oldGold = null, oldBlue = null;
        double last = 0;
        for (int i = 0; i <= steps; i++) {
            double along = d + length * i / steps;
            double u = clamp((along - d) / 3.6), phase = u * 9.5 - time * .52;
            Vec3 side = route.homeward(along).cross(UP);
            Vec3 p = route.at(along).subtract(camera).add(0, 1.67 - .6 * u + .12 * sin(phase), 0);
            double heat = light.fade(p) * pow(1 - u, 1.45);
            Vec3 edge = side.scale(.41 * (1 - u)).add(0, .18 + .12 * cos(phase), 0);
            Vec3 offset = side.scale(.26 * cos(phase)).add(0, .23 * sin(phase), 0);
            Vec3 gold = p.add(offset), blue = p.subtract(offset);
            if (previous != null) {
                light.stroke(previous, p, oldEdge.scale(1.65), edge.scale(1.65), AZURE, AZURE, last, heat);
                light.stroke(previous, p, UP.scale(.35), UP.scale(.35), ICE, ICE, .68 * last, .68 * heat);
                light.stroke(oldGold, gold, oldEdge.scale(.5), edge.scale(.5), CORE, AMBER, last, heat);
                if (!light.minimal) {
                    light.stroke(oldBlue, blue, oldEdge.scale(.38), edge.scale(.38), ICE, AZURE, last, heat);
                    light.beam(oldGold, gold, .065, AMBER, heat);
                    if (light.detailed && i % 4 == 1) light.star(blue, .21, ICE, heat);
                }
            }
            previous = p;
            oldEdge = edge;
            oldGold = gold;
            oldBlue = blue;
            last = heat;
        }
    }

    void blade(HoofBlade blade) {
        double age = time - blade.launch();
        double duration = blade.duration(), past = age - duration;
        if (age < 0 || past >= 4 || blade.origin().distanceToSqr(camera) > 51 * 51) return;
        Vec3 head = blade.at(age).subtract(camera);
        double power = light.fade(head);
        if (power <= 0) return;
        Vec3 axis = blade.tip().subtract(blade.origin()).normalize();
        Vec3 side = axis.cross(UP);
        double decay = power * clamp(1 - max(0, past) / 4);
        // A fading, serrated split in the ground, with a hot keel and a blue lower edge.
        Vec3 last = head;
        int count = light.minimal ? 3 : 8;
        for (int i = 1; i <= count; i++) {
            double t = (double) i / count;
            Vec3 next = blade.at(min(age, duration) * (1 - t)).subtract(camera)
                    .add(side.scale(.056 * sin(i * 1.9) * sin(PI * t))).add(0, -.21 * t, 0);
            Vec3 width = side.scale(.30 * (1.1 - t));
            double energy = decay * (1.12 - t);
            light.stroke(last, next, width, width, AMBER, AZURE, energy, energy * .67);
            light.beam(last, next, .082, CORE, energy);
            if (!light.minimal) light.stroke(last, next, UP.scale(.20), UP.scale(.1), 0xff5525, AMBER, energy, energy * .42);
            last = next;
        }
        if (past >= 0) {
            double burst = clamp(1 - past / 4);
            light.star(head, .46 * burst, AMBER, decay);
            if (duration < 5.99) ring(head.add(0, -.19, 0), .42 - .31 * burst, .09, CORE, decay);
            return;
        }

        // A folded crescent: two faces on each wing rise from the cutting edge to the spine.
        Vec3 nose = head.add(axis.scale(.14));
        Vec3 top = head.add(0, .18, 0), bottom = head.add(0, -.15, 0);
        Vec3 heel = head.subtract(axis.scale(.26));
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 horn = head.add(side.scale(sign * .27)).subtract(axis.scale(.32)).add(0, .04, 0);
            light.face(nose, top, heel, horn, 0xffc254, .93 * power);
            light.face(nose, bottom, heel, horn, 0xaf391c, .93 * power);
            light.beam(nose, horn, .094, CORE, power);
            light.beam(horn, heel, .1, ICE, power);
            if (!light.minimal) light.beam(horn, top, .22, AMBER, .84 * power);
        }
        light.beam(nose, top, .12, CORE, power);
        light.star(head, .52, AMBER, power);
    }

    void burst(Vec3 position, HoofSync.Kind kind, double age) {
        Vec3 p = position.subtract(camera);
        boolean loading = kind == HoofSync.Kind.SEAL;
        double u = age / (loading ? HoofRun.DELAY_TICKS : 7);
        double power = light.fade(p);
        if (u < 0 || u >= 1 || power <= 0) return;
        int hue = switch (kind) {
            case HIT, FORK -> AMBER;
            case BLOCK -> 0xff632c;
            default -> ICE;
        };
        p = p.add(0, .08, 0);
        double expansion = sqrt(u);
        double radius = loading ? .91 - u * .76 : .12 + expansion * (kind == HoofSync.Kind.HIT ? .48 : .79);
        double energy = power * (loading ? .5 + u * .5 : 1 - u);
        ring(p, radius, .06 + .12 * (1 - u), hue, energy);
        light.star(p.add(0, .12, 0), loading ? .26 + .27 * u : .9 - .68 * u, CORE, energy);
        if (loading || light.minimal || p.lengthSqr() > 28 * 28) return;
        // Short ballistic splinters. Only the bright moving blade has collision.
        int count = light.detailed ? 9 : 4;
        for (int i = 0; i < count; i++) {
            double angle = i * 2 * PI / count + .17;
            Vec3 axis = new Vec3(cos(angle), 0, sin(angle));
            Vec3 tip = p.add(axis.scale(radius * (.65 + i % 4 * .18)))
                    .add(0, 4 * u * (1 - u) * (.21 + i % 3 * .14), 0);
            Vec3 tail = tip.subtract(axis.scale(.17 * (1 - u))).add(0, .24 * (u - .5), 0);
            light.beam(tip, tail, .09, i % 3 == 0 ? CORE : hue, energy);
        }
    }

    private void ring(Vec3 p, double radius, double width, int color, double power) {
        int steps = light.minimal || p.lengthSqr() > 24 * 24 ? 10 : 22;
        Vec3 last = p.add(radius, 0, 0);
        for (int i = 1; i <= steps; i++) {
            double a = i * PI * 2 / steps;
            Vec3 next = p.add(radius * cos(a), 0, radius * sin(a));
            light.beam(last, next, width, color, power);
            last = next;
        }
    }

    private void footprint(float z) {
        // Gold heel, pale toe, open in the opposite direction to the charge.
        tile(-0.11F, 0.055F, z - 0.10F, z - 0.055F, GOLD);
        tile(-0.11F, 0.055F, z + 0.055F, z + 0.10F, GOLD);
        tile(0.04F, 0.09F, z - 0.08F, z + 0.08F, LIGHT);
        tile(0.09F, 0.12F, z - 0.04F, z + 0.04F, LIGHT);
    }

    private void tile(float x, float end, float z, float side, int color) {
        v(x, 0, z, color); v(end, 0, z, color); v(end, 0, side, color); v(x, 0, side, color);
    }

    private void rider(float distance) {
        float gallop = distance * 2.1F;
        float lift = (float) Math.cos(gallop * 2) * 0.055F;
        poses.translate(0, 0.08F + lift, 0);
        // Haunches, breastplate, neck and mane.
        box(-0.05F, 0.86F, 0, 1.42F, 0.58F, 0.58F, GOLD);
        box(0.51F, 0.91F, 0, 0.22F, 0.59F, 0.63F, LIGHT);
        box(-0.18F, 1.08F, 0, 0.67F, 0.23F, 0.66F, BRONZE);
        poses.pushPose();
        poses.translate(0.51F, 1.02F, 0);
        poses.mulPose(Axis.ZP.rotation(-0.46F + lift));
        box(0, 0.23F, 0, 0.37F, 0.73F, 0.39F, GOLD);
        box(-0.20F, 0.32F, 0, 0.13F, 0.65F, 0.22F, LIGHT);
        poses.popPose();
        box(0.91F, 1.54F, 0, 0.59F, 0.35F, 0.39F, LIGHT);
        box(1.2F, 1.42F, 0, 0.24F, 0.26F, 0.32F, GOLD);
        box(0.96F, 1.56F, 0, 0.072F, 0.062F, 0.405F, SHADOW);

        // Knight with a narrow visor and a split, streaming cloak.
        box(-0.08F, 1.43F, 0, 0.37F, 0.59F, 0.45F, BRONZE);
        box(0.015F, 1.92F, 0, 0.39F, 0.41F, 0.41F, LIGHT);
        box(0.19F, 1.94F, 0, 0.085F, 0.075F, 0.43F, SHADOW);
        box(-0.03F, 2.13F, 0, 0.38F, 0.13F, 0.08F, GOLD);
        box(-1.05F, 0.96F - lift, 0, 0.76F, 0.18F, 0.21F, LIGHT);
        box(-1.4F, 0.88F - lift, 0, 0.42F, 0.1F, 0.12F, GOLD);
        for (int side = -1; side <= 1; side += 2) {
            float z = side * 0.22F;
            box(0.73F, 1.77F, side * 0.125F, 0.09F, 0.19F, 0.08F, GOLD);
            box(-0.08F, 1.64F, z, 0.42F, 0.24F, 0.25F, GOLD);
            box(0.18F, 1.48F, z, 0.43F, 0.14F, 0.14F, LIGHT);
            box(-0.04F, 1.07F, side * 0.33F, 0.24F, 0.52F, 0.16F, SHADOW);
            box(-0.46F, 1.56F, z * 0.6F, 0.58F, 0.28F, 0.25F, 0xCA2840AA);
            box(-0.46F, 1.67F, z * 1.15F, 0.62F, 0.05F, 0.05F, LIGHT);
            leg(0.46F, z, gallop + side * 0.65F);
            leg(-0.55F, z, gallop + 3.14F + side * 0.65F);
        }
    }

    private void leg(float x, float z, float phase) {
        poses.pushPose();
        poses.translate(x, 0.72F, z);
        poses.mulPose(Axis.ZP.rotation((float) Math.sin(phase) * 0.77F));
        box(0, -0.16F, 0, 0.17F, 0.39F, 0.16F, GOLD);
        poses.translate(0, -0.32F, 0);
        poses.mulPose(Axis.ZP.rotation(-0.42F * (1 + (float) Math.cos(phase))));
        box(0, -0.15F, 0, 0.11F, 0.36F, 0.13F, BRONZE);
        box(0.02F, -0.32F, 0, 0.18F, 0.14F, 0.16F, LIGHT);
        poses.popPose();
    }

    private void box(float x, float y, float z, float w, float h, float depth, int c) {
        float l = x - w / 2, r = x + w / 2, b = y - h / 2, t = y + h / 2;
        float n = z - depth / 2, f = z + depth / 2;
        v(l,b,n,c); v(l,b,f,c); v(l,t,f,c); v(l,t,n,c);
        v(r,b,n,c); v(r,b,f,c); v(r,t,f,c); v(r,t,n,c);
        v(l,b,n,c); v(r,b,n,c); v(r,t,n,c); v(l,t,n,c);
        v(l,b,f,c); v(r,b,f,c); v(r,t,f,c); v(l,t,f,c);
        v(l,b,n,c); v(r,b,n,c); v(r,b,f,c); v(l,b,f,c);
        v(l,t,n,c); v(r,t,n,c); v(r,t,f,c); v(l,t,f,c);
    }

    private void v(float x, float y, float z, int color) {
        int alpha = (int) ((color >>> 24) * opacity);
        vertices.vertex(poses.last().pose(), x, y, z).color(color & 0xFFFFFF | alpha << 24).endVertex();
    }
}
