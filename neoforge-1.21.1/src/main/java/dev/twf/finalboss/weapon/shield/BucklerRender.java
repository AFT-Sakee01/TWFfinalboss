package dev.twf.finalboss.weapon.shield;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.twf.finalboss.client.RenderCompat;
import dev.twf.finalboss.weapon.shield.BucklerClient.*;
import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static java.lang.Math.*;

/** A banked wheel of four blades, lit edges and two trailing filaments. */
final class BucklerRender {
    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath("twffinalboss",
            "textures/item/mirror_buckler/flight.png");


    static final int GOLD = 0xffb32e, SILVER = 0x68ddff, PEARL = 0xf2fcff;
    private static final Vec3 Y = new Vec3(0, 1, 0);
    private static final Vec3 Z = new Vec3(0, 0, 1);

    static void world(RenderLevelStageEvent event, int ticks, Collection<View> views, Collection<Volley> volleys,
                      Collection<Burst> bursts) {
        float delta = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && !views.isEmpty()) {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            RenderType type = RenderType.entityCutoutNoCull(ATLAS);
            VertexConsumer out = buffers.getBuffer(type);
            for (View view : views) {
                Wheel w = new Wheel(view, delta, event.getCamera().getPosition(), ticks);
                if (w.p.lengthSqr() < 48 * 48 && w.p.lengthSqr() > .85) w.body(out, event.getPoseStack().last());
            }
            buffers.endBatch(type);
        }
        boolean particlePass = RenderCompat.useParticlePass();
        if (event.getStage() != (particlePass ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        MirrorLight light = new MirrorLight(event.getCamera(), event.getPoseStack(),
                Minecraft.getInstance().options.particles().get() != ParticleStatus.ALL);
        try {
            for (View view : views) {
                Wheel wheel = new Wheel(view, delta, light.eye, ticks);
                wheel.light(light, view, delta);
            }
            for (Volley volley : volleys) MoonArt.draw(light, volley, ticks - volley.birth - 1 + delta);
            for (Burst burst : bursts) MoonArt.burst(light, burst, ticks - burst.birth() - 1 + delta);
        } finally {
            light.finish();
            if (!particlePass) RenderSystem.depthMask(false);
        }
    }

    static final class Wheel {
        final Vec3 p, x, y, normal;
        final double size, remaining, gap;
        final boolean returning, ready;

        Wheel(View view, float partial, Vec3 eye, int ticks) {
            p = view.at(0, partial).subtract(eye);
            size = min(1.04, p.length() * .26);
            remaining = max(0, view.frame.remaining() - (ticks - view.tick - 1 + partial));
            gap = min(.048, remaining * .016);
            returning = view.frame.remaining() <= BucklerFlight.AFTER_TURN;
            ready = view.frame.remaining() <= BucklerFlight.WINDOW;
            double turn = (view.spin + partial) * .91;
            Vec3 edge = view.normal.cross(abs(view.normal.y) < .99 ? Y : Z).normalize();
            double bank = .48 + .16 * sin(turn * .31);
            Vec3 tilt = edge.cross(view.normal).scale(cos(bank)).add(view.normal.scale(sin(bank)));
            x = edge.scale(cos(turn)).add(tilt.scale(sin(turn)));
            y = tilt.scale(cos(turn)).subtract(edge.scale(sin(turn)));
            normal = x.cross(y);
        }

        Vec3 at(double dx, double dy, double dz) {
            return p.add(x.scale(dx * size)).add(y.scale(dy * size)).add(normal.scale(dz * size));
        }

        Vec3 rim(double angle, double radius, double depth) {
            return at(cos(angle) * radius, sin(angle) * radius, depth);
        }

        void body(VertexConsumer out, PoseStack.Pose pose) {
            // Two faces sit either side of a faceted brass rim. Reverse side stays readable for allies.
            for (int sign = -1; sign <= 1; sign += 2) {
                tile(out, pose, -.5, .5, .039 * sign, 0, 0, 64);
                for (int j = 0; j < 2; j++) {
                    for (int i = 0; i < 2; i++) {
                        tile(out, pose, (i - 1) * .5 + (i * 2 - 1) * gap, (1 - j) * .5 - (j * 2 - 1) * gap,
                                .048 * sign, 64 + i * 32, j * 32, 32);
                    }
                }
            }
        }

        void tile(VertexConsumer out, PoseStack.Pose pose, double x, double y, double z, int u, int v, int span) {
            double s = span / 64.;
            Vec3 n = z > 0 ? normal : normal.reverse();
            vertex(out, pose, at(x, y - s, z), u, v + span, n);
            vertex(out, pose, at(x + s, y - s, z), u + span, v + span, n);
            vertex(out, pose, at(x + s, y, z), u + span, v, n);
            vertex(out, pose, at(x, y, z), u, v, n);
        }

        void light(MirrorLight g, View view, float partial) {
            double power = g.visibility(p);
            if (power <= 0) return;
            int color = returning ? SILVER : GOLD;
            boolean sparse = g.sparse || p.lengthSqr() > 24 * 24;
            double z = normal.dot(p) < 0 ? .06 : -.06;
            for (int i = 0; i < 16; i++) {
                double a = i * PI / 8, b = (i + 1) * PI / 8;
                g.facet(rim(a, .4, .04), rim(b, .4, .04), rim(b, .4, -.04), rim(a, .4, -.04),
                        i % 2 == 0 ? 0xffbf61 : 0x8d4628, power);
            }
            for (int blade = 0; blade < 4; blade++) {
                double a = (blade + .5) * PI / 2;
                Vec3 tip = rim(a, .5 + gap, z);
                Vec3 prev = tip;
                for (int j = 1; j <= 6; j++) {
                    double f = j / 6.;
                    Vec3 next = rim(a - f * 1.34, .5 + gap - .075 * f * f, z);
                    g.taper(prev, next, .105 * (1.16 - f), .105 * (1 - f), blade % 2 == 0 ? GOLD : SILVER,
                            power * (1.16 - f), power * (1 - f));
                    prev = next;
                }
                if (!sparse) g.cross(tip, .095, color, power);
            }
            g.halo(p, size * .82, color, .37 * power);
            if (ready) {
                g.cross(at(0, 0, z * 1.6), size * (.32 + .045 * sin(remaining * 2)), PEARL, 1.7 * power);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 prev = null;
                int n = sparse ? 4 : 6;
                for (int i = 0; i <= n; i++) {
                    double f = 1 - i / (double) n;
                    Vec3 old = view.at(i, partial).subtract(g.eye);
                    Vec3 point = old.add(x.scale(sign * .34 * f * cos(.92 * i)))
                            .add(y.scale(-sign * .34 * f * sin(.92 * i)));
                    if (prev != null && point.lengthSqr() > 1 && prev.lengthSqr() > 1) {
                        double strength = power * ((sign == 1) == returning ? .99 : .71);
                        g.taper(prev, point, .14 * (f + 1. / n), .14 * f, sign == 1 ? SILVER : GOLD,
                                strength * (f + 1. / n), strength * f);
                    }
                    prev = point;
                }
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, int u, int v, Vec3 n) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(255, 255, 255, 255).setUv(u / 128F, v / 128F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }

    static void hud(RenderGuiEvent.Post event, boolean window, int flash, int cooldown) {
        GuiGraphics gui = event.getGuiGraphics();
        int x = gui.guiWidth() / 2;
        int y = gui.guiHeight() / 2 + 25;
        if (cooldown > 0) {
            int bar = 28 * (BucklerFlight.COOLDOWN - cooldown) / BucklerFlight.COOLDOWN;
            gui.fill(x - 15, y + 14, x + 15, y + 17, 0xAA16152E);
            gui.fill(x - 14, y + 15, x - 14 + bar, y + 16, flash > 0 ? 0xFFFFFFFF : 0xFF79CBFF);
        }
        if (flash > 0) {
            int gap = Math.max(0, flash - 3);
            gui.blit(ATLAS, x - 10, y - 10, 20, 20, 0F, 0F, 64, 64, 128, 128);
            for (int j = 0; j < 2; j++) {
                for (int i = 0; i < 2; i++) {
                    gui.blit(ATLAS, x - 10 + i * 10 + (2 * i - 1) * gap, y - 10 + j * 10 + (2 * j - 1) * gap,
                            10, 10, 64F + 32 * i, 32F * j, 32, 32, 128, 128);
                }
            }
        }
        if (window || flash > 0) gui.blit(ATLAS, x - 12, y - 12, 24, 24, 0F, 64F, 64, 64, 128, 128);
    }
}
