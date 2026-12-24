package dev.twf.finalboss.boss.armor.fx;

import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.armor.fx.ArmorScene.*;
import static java.lang.Math.*;

final class ArmorHud {
    private static final int INK = 0xe4130f24;
    private ArmorHud() {}

    private static void diamond(GuiGraphics g, int x, int y, int radius, int color) {
        for (int row = -radius; row <= radius; row++) {
            int dx = radius - abs(row);
            g.fill(x - dx, y + row, x + dx + 1, y + row + 1, color);
        }
    }

    static void meter(GuiGraphics g, int armorHeight, ArmorState state, double now, boolean pair) {
        int x = g.guiWidth() / 2 - 51, y = max(10, g.guiHeight() - max(49, armorHeight) - 6);
        if (pair) {
            int stars = state == null ? 0 : state.stars;
            for (int i = 0; i < 3; i++) {
                int u = x + (i - 1) * 10;
                boolean filled = i < stars;
                int size = filled && i == stars - 1 && state.pick.live(now) && state.pick.age(now) < 5 ? 4 : 3;
                diamond(g, u, y, size + 1, INK);
                diamond(g, u, y, size, filled ? STARS[i] | 0xff000000 : 0xff85709b);
                diamond(g, u, y, size - 1, filled ? 0xfff9fbff : INK);
            }
        }
        if (state == null) return;
        if (state.bell.live(now)) {
            int gap = state.toll ? max(0, 3 - (int)state.bell.age(now)) : 2;
            for (int i = -3; i <= 3; i++) {
                int w = 4 - abs(i) / 2;
                for (int side = -1; side <= 1; side += 2) {
                    int u = x + 34 + side * (w + gap);
                    g.fill(u - 1, y + i, u + 2, y + i + 1, INK);
                    g.fill(u, y + i, u + 1, y + i + 1, 0xffffcc55);
                }
            }
            diamond(g, x + 34, y, state.toll ? 2 : 1, 0xfffff6bd);
        }
        if (state.open.live(now)) {
            double progress = smooth(state.open.age(now) / 8);
            for (int side = -1; side <= 1; side += 2) {
                for (int j = 0; j < 6; j++) {
                    int u = x + side * (15 + (int) ((6 - j) * progress * 1.5));
                    g.fill(u - 1, y - 5 + j, u + 2, y - 4 + j, 0xff000000 | GuardArt.FACE[j]);
                }
            }
        }
        if (state.ward.live(now) || state.fracture.live(now)) {
            boolean broken = state.fracture.live(now) && state.shattered;
            int lift = state.fracture.live(now) ? (int)(state.fracture.age(now) * .49) : 0;
            for (int i = 0; i < 6; i++) {
                int u = x - 18 + i * 6 + (i < 3 ? -lift : lift);
                int v = y - 9 + (broken ? i % 2 * lift : 0);
                g.fill(u, v, u + 6, v + 4, INK);
                int w = (int) ceil(4 * unit(state.strength * .01 - i));
                if (w > 0 || broken)
                    g.fill(u + 1, v + 1, u + 1 + (broken ? 4 : w), v + 3, broken ? 0xffff9cc4 : 0xff8af4ff);
            }
        }
    }

    record Pointer(int x, int y, float turn, int elevation) {}

    /** Reject the live camera frustum including sprint, zoom, third person and aspect.
     * Outside it, use a compass bearing. Rear center is down, not a mirrored left/right. */
    static Pointer pointer(int w, int h, double x, double y, double z, double yaw,
                           double height, double range, double projX, double projY) {
        if (z > 0 && abs(x * projX) <= z && abs(y * projY) <= z) return null;
        boolean vertical = range < .18 || abs(height) > 3 * range;
        double angle = vertical ? (height < 0 ? PI : 0) : yaw;
        double dx = sin(angle), dy = -cos(angle);
        double extent = min(max(1, w / 2 - 18) / max(.0001, abs(dx)),
                            max(1, h / 2 - (dy > 0 ? 65 : 23)) / max(.0001, abs(dy)));
        int elevation = abs(height) < max(.45, range * .16) ? 0 : height > 0 ? 1 : -1;
        return new Pointer(w / 2 + (int)round(dx * extent), h / 2 + (int)round(dy * extent),
                (float)angle, elevation);
    }

    static boolean warning(GuiGraphics g, Camera camera, Vec3 center, ArmorState state,
                           double now, double projX, double projY) {
        var warn = state.warn;
        if (!warn.live(now)) return false;
        double age = warn.age(now);
        Vec3 at = warn.at().add(warn.dir().scale(min(age, max(0, state.eta - .55))));
        Vec3 view = at.subtract(camera.getPosition()), d = at.subtract(center);
        double yaw = atan2(-d.x, d.z) - toRadians(camera.getYRot());
        Pointer p = pointer(g.guiWidth(), g.guiHeight(), -view.dot(new Vec3(camera.getLeftVector())),
                view.dot(new Vec3(camera.getUpVector())), view.dot(new Vec3(camera.getLookVector())),
                yaw, d.y, d.horizontalDistance(), projX, projY);
        if (p == null) return false;
        int x = p.x, y = p.y;
        // Behind-left can coincide with the stars and fracture bar at small GUI scales.
        if (x > g.guiWidth() / 2 - 101 && x < g.guiWidth() / 2 - 3)
            y = min(y, max(g.guiHeight() / 2 + 12, g.guiHeight() - 95));
        int color = state.eta - age <= 4 ? 0xffffcfed : 0xffff6cd9;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.mulPose(Axis.ZP.rotation(p.turn));
        for (int i = 0; i < 5; i++)
            g.fill(-i - 1, -13 + i, i + 2, -10 + i, INK);
        for (int i = 0; i < 5; i++)
            g.fill(-i, -12 + i, i + 1, -11 + i, color);
        pose.popPose();
        diamond(g, x, y, 6, INK);
        diamond(g, x, y, 5, color);
        diamond(g, x, y, 3, INK);
        g.fill(x - 1, y - 1, x + 2, y + 1, 0xfffff3fc);
        g.fill(x, y, x + 1, y + 3, 0xfffff3fc);
        if (p.elevation != 0) {
            int v = y - p.elevation * 6;
            for (int side = -1; side <= 1; side += 2) {
                int u = x + side * 8;
                g.fill(u - 3, v - 1, u + 4, v + 2, INK);
                g.fill(u - 2, v, u + 3, v + 1, color);
            }
        }
        return true;
    }
}
