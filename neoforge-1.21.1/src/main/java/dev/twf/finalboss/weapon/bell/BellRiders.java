package dev.twf.finalboss.weapon.bell;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.weapon.bell.BellLight.*;
import static java.lang.Math.*;

/** Three mounted lancers with a short lead-in. The saddle crosses the lock on each server beat. */
final class BellRiders {
    private static final ResourceLocation COAT = ResourceLocation.withDefaultNamespace("textures/entity/horse/horse_white.png");
    private static final String[] PARTS = {
            "body", "head_parts", "right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg"
    };
    private static ModelPart horse;

    private BellRiders() {}

    static void reset() {
        horse = null;
    }

    static void draw(Minecraft mc, PoseStack pose, MultiBufferSource models, BellLight g, Vec3 root,
                     double age, double alpha) {
        for (int lane = 0; lane < BellSequence.RIDERS; lane++) {
            double dt = age - (lane + 1) * BellSequence.INTERVAL;
            if (dt < -11 || dt >= 10) continue;
            Vec3 dir = BellArea.DIRECTIONS[lane], side = dir.cross(UP);
            Vec3 floor = root.add(0, .065, 0);
            tracks(g, floor, dir, side, dt, alpha);
            double power = alpha * clamp((dt + 11) / 4) * clamp((6 - dt) / 2.2);
            if (power <= .005) continue;
            double x = max(-1, dt / 6) * BellArea.HALF_LENGTH;
            Vec3 p = floor.add(dir.scale(x));
            power *= clamp((p.add(0, 1.45, 0).length() - .68) / 1.75);
            if (power <= .005 || p.dot(g.look) < -3) continue;
            double drive = clamp((dt + 8) / 2);
            double gait = (dt + 6) * (.44 + drive * .62);
            double bob = .075 * sin(gait + .7) + .08 * (1 - drive);
            Vec3 mount = p.add(0, bob, 0);
            horse(mc, pose, models, mount, dir, gait, drive, power);
            knight(g, mount, dir, side, drive, power);
            g.pool(p, 1.05, IRIS, power * .63);
            g.disc(mount.add(dir.scale(.66)).add(0, 1.16, 0), .82, ICE, power * .48);
            if (!g.simple) mane(g, mount, dir, side, gait, drive, power);
        }
    }

    private static void horse(Minecraft mc, PoseStack pose, MultiBufferSource models, Vec3 p,
                              Vec3 dir, double gait, double drive, double alpha) {
        if (horse == null) horse = mc.getEntityModels().bakeLayer(ModelLayers.HORSE);
        float swing = (float) (.20 + .61 * drive);
        horse.getChild(PARTS[2]).xRot = swing * (float) sin(gait - .34);
        horse.getChild(PARTS[3]).xRot = swing * (float) sin(gait + .34);
        horse.getChild(PARTS[4]).xRot = -swing * (float) sin(gait - .21) - .12F;
        horse.getChild(PARTS[5]).xRot = -swing * (float) sin(gait + .47);
        horse.getChild("head_parts").xRot = (float) (.48 + .24 * drive + .09 * sin(gait));
        horse.getChild("body").getChild("tail").xRot = (float) (.68 + .62 * drive + .12 * cos(gait));
        pose.pushPose();
        pose.translate(p.x, p.y + 1.47, p.z);
        pose.mulPose(Axis.YP.rotation((float) (-atan2(dir.z, dir.x) - PI / 2)));
        pose.scale(-.94F, -.94F, .94F);
        var mesh = models.getBuffer(RenderType.entityTranslucent(COAT));
        for (String part : PARTS) {
            horse.getChild(part).render(pose, mesh, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    ((int) (165.75 * alpha) << 24) | 0x6b9cff);
        }
        pose.popPose();
    }

    private static void knight(BellLight g, Vec3 p, Vec3 dir, Vec3 side, double drive, double a) {
        Vec3 seat = p.subtract(dir.scale(.17)).add(0, 1.24, 0);
        Vec3 shoulder = seat.add(dir.scale(.12 + .24 * drive)).add(0, .63 - .10 * drive, 0);
        Vec3 helmet = shoulder.add(dir.scale(.1)).add(0, .27, 0);
        g.facet(seat, shoulder, .21, .34, 0x45409b, .9 * a);
        g.facet(shoulder, helmet, .19, .26, 0x302665, a);
        g.facet(helmet, helmet.add(0, .23, 0), .26, .13, BLUE, a);
        Vec3 visor = helmet.add(dir.scale(.2));
        g.beam(visor.subtract(side.scale(.15)), visor.add(side.scale(.15)), .1, SUN, a);
        g.beam(visor.add(0, -.13, 0), visor.add(0, .1, 0), .065, HOT, a);
        g.arc(helmet.subtract(dir.scale(.19)), side, UP, .35, -.28, PI + .56, .069, IRIS, a, 14);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 flank = side.scale(sign);
            Vec3 arm = shoulder.add(flank.scale(.27));
            Vec3 hand = arm.add(dir.scale(.34)).add(0, -.26, 0);
            Vec3 knee = seat.add(dir.scale(.27)).add(flank.scale(.39)).add(0, -.23, 0);
            g.facet(seat.add(flank.scale(.17)), knee, .14, .11, BLUE, a);
            g.facet(knee, knee.subtract(dir.scale(.13)).add(0, -.3, 0), .13, .075, IRIS, a);
            g.facet(arm, hand, .16, .076, IRIS, a);
            g.facet(arm.add(0, -.1, 0), arm.add(0, .12, 0), .21, .1, BLUE, a);
            g.beam(arm.subtract(dir.scale(.19)), arm.add(dir.scale(.2)), .095, ICE, a);
            Vec3 cheek = p.add(dir.scale(.91)).add(flank.scale(.17)).add(0, 1.46, 0);
            g.beam(cheek, cheek.subtract(dir.scale(.43)).add(0, -.39, 0), .11, ICE, a * .85);
            g.star(cheek, .085, HOT, a);
            if (sign == 1) {
                Vec3 aim = dir.add(0, .52 - .60 * drive, 0).normalize();
                Vec3 tail = hand.subtract(aim.scale(1.17)), collar = hand.add(aim.scale(1.17));
                Vec3 point = collar.add(aim.scale(.77));
                g.facet(tail, collar, .042, .063, GOLD, a);
                g.facet(collar, point, .145, 0, ICE, a);
                g.beam(tail, collar, .102, GOLD, a);
                g.beam(collar, point, .21, HOT, a);
                g.beam(collar.add(0, .13, 0), point, .092, ICE, a);
                g.star(point, .23, HOT, a);
            }
        }
    }

    private static void tracks(BellLight g, Vec3 floor, Vec3 dir, Vec3 side, double dt, double alpha) {
        double approach = clamp((dt + 11) / 4) * clamp((2 - dt) / 3);
        Vec3 start = floor.subtract(dir.scale(BellArea.HALF_LENGTH));
        if (approach > 0) {
            g.beam(start, floor.add(dir.scale(BellArea.HALF_LENGTH)), .074, GOLD, .48 * alpha * approach);
        }
        if (abs(dt) < 2.5) g.star(floor.add(0, .25, 0), .43, SUN, alpha * (1 - abs(dt) / 2.5));
        int prints = g.simple ? 6 : 12;
        for (int i = 0; i < prints; i++) {
            double f = (i + .5) / prints;
            double age = dt - (12 * f - 6);
            if (age < 0 || age >= 4.5) continue;
            Vec3 at = start.add(dir.scale(f * 2 * BellArea.HALF_LENGTH)).add(side.scale(i % 2 == 0 ? -.23 : .23));
            double power = alpha * (1 - age / 4.5);
            g.arc(at, dir, side, .146, -2.16, 4.32, .089, SUN, power, 7);
            g.pool(at, .39, GOLD, .75 * power);
            if (!g.simple) {
                Vec3 spark = at.add(0, .43 * sin(PI * age / 4.5), 0).subtract(dir.scale(age * .15));
                g.beam(spark, spark.add(dir.scale(.18)), .072, GOLD, power);
            }
        }
    }

    private static void mane(BellLight g, Vec3 p, Vec3 dir, Vec3 side, double gait, double drive, double a) {
        for (int i = 0; i < 5; i++) {
            int sign = i % 2 == 0 ? 1 : -1;
            Vec3 anchor = p.add(dir.scale(i == 4 ? .1 : -.44))
                    .add(side.scale(.22 * sign)).add(0, .83 + .27 * i, 0);
            Vec3 prev = anchor;
            for (int k = 1; k <= 8; k++) {
                double u = k / 8.;
                Vec3 point = anchor.subtract(dir.scale(u * (1 + drive * (1.48 + .18 * i))))
                        .add(side.scale(.27 * u * cos(gait * .6 + i + k * .71)))
                        .add(0, u * (.24 * sin(k * .66 + i + gait) + .21), 0);
                double fade = a * (1 - u);
                g.ribbon(prev, point, UP.scale(.27 * (1.125 - u)), UP.scale(.27 * (1 - u)),
                        i % 2 == 0 ? IRIS : BLUE, fade + a / 8, fade);
                g.beam(prev, point, .094, ICE, fade * .83);
                prev = point;
            }
        }
    }
}
