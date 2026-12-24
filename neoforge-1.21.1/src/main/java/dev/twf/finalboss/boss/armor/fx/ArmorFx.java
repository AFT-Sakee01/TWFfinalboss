package dev.twf.finalboss.boss.armor.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.ArmorVisualPass;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.client.RenderCompat;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Client main thread only. No client-created entities, hit tests or gameplay packets. */
@EventBusSubscriber(modid = TwfFinalBoss.ID, value = Dist.CLIENT)
public final class ArmorFx {
    private ArmorFx() {}

    private static final Map<Integer, Tracked> effects = new HashMap<>();
    private static ClientLevel world;
    private static long tick;
    private static long lastAlert = -100;
    private static float projX = .8f, projY = 1.43f;

    private static final class Tracked {
        final ArmorState state = new ArmorState();
        final long created = tick;
        Player player;
        boolean seenPair, seenSet, alert;

        boolean remove(int id) {
            if (!state.active(tick)) return true;
            // A start-tracking snapshot may precede the player and equipment packets.
            if (player == null && world.getEntity(id) instanceof Player p) player = p;
            if (player == null) return tick - created > 10;
            if (player.isRemoved() || !player.isAlive() || player.isSpectator() || world.getEntity(id) != player)
                return true;
            int count = ArmorGear.count(player);
            boolean settled = tick - created > 5;
            if (count >= 2) seenPair = true;
            else if (seenPair || settled) state.stars = 0;
            if (count == 4) seenSet = true;
            else if (seenSet || settled) {
                state.open = ArmorState.OFF;
                state.flight = null;
            }
            if (!ArmorGear.worn(player, EquipmentSlot.HEAD)) state.warn = ArmorState.OFF;
            if (!state.warn.live(tick)) alert = false;
            if (settled) {
                if (!ArmorGear.worn(player, EquipmentSlot.CHEST)) state.bell = ArmorState.OFF;
                if (!ArmorGear.worn(player, EquipmentSlot.LEGS)) state.echo = ArmorState.OFF;
                if (!ArmorGear.worn(player, EquipmentSlot.FEET)) state.roots = ArmorState.OFF;
            }
            if (state.openingSound && state.open.live(tick) && state.open.age(tick) == 8) {
                sound(player.position().add(0, 1.3, 0), SoundEvents.AMETHYST_BLOCK_CHIME, .75f, .88f);
                state.openingSound = false;
            }
            return !state.active(tick);
        }
    }

    private static void attach(ClientLevel level) {
        if (world == level) return;
        effects.clear();
        world = level;
        tick = 0;
        lastAlert = -100;
    }

    public static void receive(int entityId, String cue, Vec3 origin, Vec3 vector, int a, int b) {
        var mc = Minecraft.getInstance();
        attach(mc.level);
        if (world == null || cue.equals("warn") && (mc.player == null || entityId != mc.player.getId())) return;
        Tracked entry = effects.computeIfAbsent(entityId, id -> new Tracked());
        if (world.getEntity(entityId) instanceof Player player) {
            if (entry.player != null && entry.player != player) {
                entry = new Tracked();
                effects.put(entityId, entry);
            }
            entry.player = player;
        }
        ArmorState state = entry.state;
        boolean audible = state.receive(tick, cue, origin, vector, a, b);
        if (cue.equals("warn")) {
            if (b == 0) entry.alert = false;
            return; // The HUD tests the actual projection before playing the directional cue.
        }
        if (!audible) return;
        Vec3 chest = origin.add(0, 1.16, 0);
        switch (cue) {
            case "crack" -> sound(chest, SoundEvents.AMETHYST_BLOCK_HIT, .67f, .64f);
            case "toll" -> sound(chest, SoundEvents.BELL_BLOCK, .66f, 1.23f);
            case "echo" -> sound(chest, SoundEvents.BEACON_POWER_SELECT, .4f, 1.83f);
            case "roots" -> sound(origin, SoundEvents.AZALEA_LEAVES_PLACE, 1, .69f);
            case "stars" -> sound(chest, SoundEvents.AMETHYST_BLOCK_CHIME, .66f, .84f + .21f * state.stars);
            case "open" -> sound(chest, SoundEvents.RESPAWN_ANCHOR_CHARGE, .55f, 1.36f);
            case "ward" -> sound(chest, SoundEvents.AMETHYST_BLOCK_HIT, .46f, 1.6f);
            case "break" -> sound(chest, SoundEvents.AMETHYST_CLUSTER_BREAK, .78f, .69f);
            case "salvo" -> {
                sound(origin, SoundEvents.BELL_BLOCK, 1.17f, .53f);
                sound(origin, SoundEvents.BELL_RESONATE, .57f, .68f);
            }
            case "impact" -> sound(origin, SoundEvents.AMETHYST_CLUSTER_BREAK, .52f, 1.21f + .14f * (a % 4));
        }
    }

    private static void sound(Vec3 at, SoundEvent event, float volume, float pitch) {
        world.playLocalSound(at.x, at.y, at.z, event, SoundSource.PLAYERS, volume, pitch, false);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) attach(null);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        attach(mc.level);
        if (mc.isPaused() || world == null) return;
        tick++;
        effects.entrySet().removeIf(e -> e.getValue().remove(e.getKey()));
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if (effects.isEmpty() || world == null || Minecraft.getInstance().level != world) return;
        boolean particles = RenderCompat.useParticlePass();
        var stage = particles ? RenderLevelStageEvent.Stage.AFTER_PARTICLES : RenderLevelStageEvent.Stage.AFTER_WEATHER;
        if (event.getStage() != stage) return;
        projX = Math.abs(event.getProjectionMatrix().m00());
        projY = Math.abs(event.getProjectionMatrix().m11());
        // A lone first-person star meter or helmet warning needs no world buffers.
        if (effects.size() == 1) {
            var only = effects.values().iterator().next();
            var view = event.getCamera();
            if (!only.state.worldVisible(tick, view.getEntity() == only.player && !view.isDetached())) return;
        }
        if (RenderCompat.deferWorldEffects(event, ArmorFx::draw)) return;
        PoseStack pose = particles ? event.getPoseStack() : new PoseStack();
        var camera = event.getCamera();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var mc = Minecraft.getInstance();
        Vec3 eye = camera.getPosition(), look = new Vec3(camera.getLookVector());
        try (var pass = new ArmorVisualPass(camera, pose)) {
            int budget = pass.sparkBudget();
            boolean reduced = mc.options.particles().get() != ParticleStatus.ALL;
            for (Tracked entry : effects.values()) {
                Player p = entry.player;
                if (p == null || !p.isAlive() || p.isRemoved() || p.isSpectator()) continue;
                boolean first = camera.getEntity() == p && !camera.isDetached();
                if (!entry.state.worldVisible(tick + partial, first)) continue;
                Vec3 pos = p.getPosition(partial);
                double distance = pos.distanceToSqr(eye);
                if (distance > 104 * 104 || pos.subtract(eye).dot(look) < -16) continue;
                boolean low = reduced || budget < 64 || distance > 28 * 28;
                if (!low) budget -= 64;
                double yaw = Math.toRadians(Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot));
                double lean = p.isVisuallySwimming() || p.isFallFlying()
                        ? Math.toRadians(90 + p.getXRot()) : p.isCrouching() ? .5 : 0;
                new ArmorScene(pass, eye, look, tick + partial, first, low, pos, yaw,
                        lean, p.getBbHeight(), p.isCrouching()).draw(entry.state);
            }
        } finally {
            if (!particles) RenderSystem.depthMask(false);
        }
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || !p.isAlive() || p.isSpectator() || mc.options.hideGui || mc.screen != null
                || mc.getCameraEntity() != p || world != mc.level) return;
        var g = event.getGuiGraphics();
        var entry = effects.get(p.getId());
        double now = tick + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int height = mc.gui.leftHeight;
        ArmorHud.meter(g, height, entry == null ? null : entry.state, now, ArmorGear.count(p) >= 2);
        if (entry == null || !ArmorGear.worn(p, EquipmentSlot.HEAD)) return;
        ArmorState state = entry.state;
        boolean shown = ArmorHud.warning(g, mc.gameRenderer.getMainCamera(), p.getBoundingBox().getCenter(),
                state, now, projX, projY);
        if (shown && !entry.alert && tick - lastAlert >= 8) {
            Vec3 source = state.warn.at().subtract(p.getEyePosition()).normalize();
            sound(p.getEyePosition().add(source.scale(2)), SoundEvents.AMETHYST_BLOCK_HIT, .45f, 1.92f);
            lastAlert = tick;
        }
        entry.alert = shown;
    }
}
