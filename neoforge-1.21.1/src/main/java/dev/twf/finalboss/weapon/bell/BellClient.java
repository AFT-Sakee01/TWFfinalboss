package dev.twf.finalboss.weapon.bell;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twf.finalboss.client.RenderCompat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.core.registries.BuiltInRegistries;

import static dev.twf.finalboss.weapon.bell.BellLight.*;
import static java.lang.Math.*;

/** Rendering only. The only moving entity we look up is the bearer of an open mark. */
@EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
public final class BellClient {
    private static final ResourceLocation BELL = ResourceLocation.fromNamespaceAndPath("twffinalboss", "four_riders_bell");
    private static final MultiBufferSource.BufferSource MODELS = MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    private static final List<Visual> ACTIVE = new ArrayList<>();
    private static ItemStack bell;

    private BellClient() {}

    private record Visual(BellCue cue, long start, int duration, BellStarArt wave) {}

    static void show(BellCue cue) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        if (cue.phase() == BellCue.Phase.CONTACT) {
            for (Visual v : ACTIVE) {
                if (v.wave != null && v.cue.owner().equals(cue.owner()) && v.cue.start() == cue.start()) {
                    v.wave.contact(cue.data());
                }
            }
            return;
        }
        // The last horse still has half a stride across the arena when the mark opens.
        ACTIVE.removeIf(v -> v.cue.owner().equals(cue.owner()) && (v.cue.phase() != BellCue.Phase.CALL
                || cue.phase() == BellCue.Phase.STOP || cue.phase() == BellCue.Phase.CALL));
        int duration = switch (cue.phase()) {
            case CALL -> BellSequence.OPEN + 10;
            case MARK -> BellSequence.WINDOW;
            case LOCK -> BellSequence.DELAY + 3;
            case WAVE -> BellStar.LIFE + 6;
            default -> 0;
        };
        if (duration == 0) return;
        long now = level.getGameTime();
        long start = cue.start() > now + 3 ? now : cue.start();
        if (now - start < duration) ACTIVE.add(new Visual(cue, start, duration,
                cue.phase() == BellCue.Phase.WAVE ? new BellStarArt() : null));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        ACTIVE.removeIf(v -> level == null || level.getGameTime() - v.start >= v.duration);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ACTIVE.clear();
            BellRiders.reset();
            bell = null;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (ACTIVE.isEmpty()) return;
        boolean particlePass = RenderCompat.useParticlePass();
        if (event.getStage() != (particlePass ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        if (RenderCompat.deferWorldEffects(event, BellClient::render)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        PoseStack pose = event.getPoseStack();
        boolean low = mc.options.particles().get() != ParticleStatus.ALL;
        BellLight g = new BellLight(event.getCamera(), pose, low);
        try {
            for (Visual v : ACTIVE) {
                double age = mc.level.getGameTime() - v.start + event.getPartialTick().getGameTimeDeltaPartialTick(false);
                if (age < 0 || age >= v.duration) continue;
                Vec3 pos = v.cue.position();
                Entity target = null;
                if (v.cue.phase() == BellCue.Phase.MARK) {
                    target = mc.level.getEntity(v.cue.data());
                    if (target == null || !target.isAlive()) continue;
                    pos = target.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false));
                }
                Vec3 p = pos.subtract(g.eye);
                double alpha = clamp(((low ? 36 : 56) - p.length()) / 10);
                if (alpha <= 0 || p.dot(g.look) < -9) continue;
                switch (v.cue.phase()) {
                    case CALL -> BellRiders.draw(mc, pose, MODELS, g, p, age, alpha);
                    case MARK -> mark(mc, pose, g, p, age, target, alpha);
                    case LOCK -> BellStarArt.lock(g, p, age, alpha);
                    case WAVE -> v.wave.draw(g, p, age, alpha);
                    default -> { }
                }
            }
        } finally {
            MODELS.endBatch();
            g.flush();
            if (!particlePass) RenderSystem.depthMask(false);
        }
    }

    private static void mark(Minecraft mc, PoseStack pose, BellLight g, Vec3 p, double age,
                             Entity target, double alpha) {
        Vec3 center = p.add(0, .065, 0);
        double r = max(.9, target.getBbWidth() / 2 + .4);
        double pulse = .78 + .21 * sin(age * .55);
        // The gap faces the observer. The shrinking gold band reads as time left to strike.
        double start = atan2(-p.z, -p.x) + PI * .16, span = PI * 1.68;
        g.arc(center, X, Z, r, start, span, .16, IRIS, pulse * alpha, 36);
        g.arc(center, X, Z, r + .13, start, span * (1 - age / BellSequence.WINDOW), .065, SUN, alpha, 30);
        for (int i = 0; i < 2; i++) {
            double angle = start + i * span;
            Vec3 end = center.add(r * cos(angle), 0, r * sin(angle));
            g.star(end, .19, GOLD, alpha);
            g.beam(end, end.add(0, .22 + .16 * pulse, 0), .095, IRIS, alpha);
        }
        Vec3 top = p.add(0, target.getBbHeight() + .55 + sin(age * .34) * .07, 0);
        alpha *= clamp((top.length() - .6) / 1.1) * clamp((BellSequence.WINDOW - age) / 3);
        if (alpha < .02 || top.dot(g.look) < .32) return;
        g.disc(top, .96, IRIS, .67 * alpha);
        g.arc(top, g.left, g.up, .55, -PI * .25, PI * 1.5, .095, IRIS, pulse * alpha, 28);
        for (int i = 0; i < 3; i++) {
            double a = PI * i / 2;
            g.star(top.add(g.left.scale(.55 * cos(a))).add(g.up.scale(.55 * sin(a))), .12, SUN, alpha);
        }
        pose.pushPose();
        pose.translate(top.x, top.y, top.z);
        pose.mulPose(Axis.YP.rotation((float) atan2(-top.x, -top.z)));
        pose.mulPose(Axis.ZP.rotation((float) (.22 * sin(age * .45))));
        float scale = (float) (.8 * sqrt(alpha));
        pose.scale(scale, scale, scale);
        if (bell == null) bell = new ItemStack(BuiltInRegistries.ITEM.get(BELL));
        mc.getItemRenderer().renderStatic(bell, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, pose, MODELS, mc.level, 0);
        pose.popPose();
    }
}
