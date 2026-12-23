package dev.twf.finalboss.weapon.staff;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.twf.finalboss.client.RenderCompat;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Client-only timelines. Server tick identifies a cast even if a player reuses the same entity ID. */
final class StaffEffects {
    private static final int LIMIT = 32;
    private static final Map<Integer, Pulse> moons = new LinkedHashMap<>();
    private static final Map<Integer, Pulse> sparks = new LinkedHashMap<>();
    private static final Map<Integer, Shot> shots = new LinkedHashMap<>();
    private static long clock;

    private record Pulse(long start, StaffNetwork.Effect effect) {}

    private static final class Shot {
        final long start = clock;
        final StaffNetwork.Launch launch;
        final EclipseBloom bloom;
        final double[] stopped = new double[EclipseBloom.COUNT];
        int hits;
        int end = EclipseBloom.END;

        Shot(StaffNetwork.Launch launch) {
            this.launch = launch;
            bloom = EclipseBloom.from(launch.sight());
            Arrays.fill(stopped, Double.POSITIVE_INFINITY);
        }
    }

    private StaffEffects() {}

    private static <T> void put(Map<Integer, T> map, int id, T value) {
        map.remove(id);
        if (map.size() >= LIMIT) map.remove(map.keySet().iterator().next());
        map.put(id, value);
    }

    static void receive(StaffNetwork.Effect effect) {
        switch (effect.style()) {
            case ORBIT, RECALL -> put(moons, effect.owner(), new Pulse(clock, effect));
            case STAR -> put(sparks, effect.owner(), new Pulse(clock, effect));
            case DISMISS -> moons.remove(effect.owner());
        }
    }

    static void launch(StaffNetwork.Launch launch) {
        moons.remove(launch.owner());
        put(shots, launch.owner(), new Shot(launch));
    }

    static void stop(StaffNetwork.Stops stops) {
        Shot shot = shots.get(stops.owner());
        if (shot == null || shot.launch.fired() != stops.fired()) return;
        if (stops.ended() && stops.elapsed() == 0) {
            shots.remove(stops.owner());
            return;
        }
        if (stops.ended()) shot.end = stops.elapsed();
        shot.hits |= stops.hitMask();
        for (int i = 0; i < EclipseBloom.COUNT; i++) {
            if ((stops.stoppedMask() & (1 << i)) != 0) {
                shot.stopped[i] = stops.elapsed() - 1 + stops.fractions()[i];
            }
        }
    }

    static void clear() {
        moons.clear();
        sparks.clear();
        shots.clear();
    }

    static void tick() {
        clock++;
        moons.values().removeIf(p -> clock - p.start > (p.effect.style() == StaffNetwork.Style.RECALL ? 5 : 15));
        sparks.values().removeIf(p -> clock - p.start > 7);
        shots.values().removeIf(s -> clock - s.start > (s.bloom == null ? 9 : s.end + 7));
    }

    // Spectators can follow the moving sun from the already-synchronized player pose.
    // Only the caster gets the selected focus. Launch packets replace both estimates.
    private static Vec3 muzzle(Minecraft mc, int id, StaffBeam.Sight preview, float partial) {
        if (mc.level == null || mc.player == null) return null;
        if (id == mc.player.getId()) return preview == null ? null : preview.sun().from();
        if (!(mc.level.getEntity(id) instanceof Player player) || player.isInvisibleTo(mc.player)) return null;
        boolean main = player.getMainHandItem().getItem() instanceof EclipseStaffItem;
        if (!main && !(player.getOffhandItem().getItem() instanceof EclipseStaffItem)) return null;
        boolean right = (player.getMainArm() == HumanoidArm.RIGHT) == main;
        return StaffBeam.tip(player.getEyePosition(partial), player.getViewVector(partial),
                player.getViewYRot(partial), right);
    }

    static void render(RenderLevelStageEvent event, StaffBeam.Sight preview) {
        if (moons.isEmpty() && shots.isEmpty() && sparks.isEmpty()) return;
        boolean particlePass = RenderCompat.useParticlePass();
        if (event.getStage() != (particlePass ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        // In the weather pass LevelRenderer has applied the view matrix already.
        var pose = particlePass ? event.getPoseStack().last().pose() : new Matrix4f();
        Minecraft mc = Minecraft.getInstance();
        StaffLight light = new StaffLight(event.getCamera(), pose, mc.options.particles().get() == ParticleStatus.MINIMAL);
        double time = clock + event.getPartialTick();
        try {
            for (Pulse moon : moons.values()) {
                Vec3 p = moon.effect.beam().from().subtract(light.eye);
                if (p.lengthSqr() > 48 * 48) continue;
                double age = time - moon.start;
                boolean recall = moon.effect.style() == StaffNetwork.Style.RECALL;
                double fade = StaffLight.sat(recall ? 1 - age / 5 : (15 - age) / 4);
                EclipseArt.emitter(light, p, true, time, .35 * (recall ? fade : 1), fade);
                if (recall) EclipseArt.impact(light, p, true, age, false);
                Vec3 tip = recall ? null : muzzle(mc, moon.effect.owner(), preview, event.getPartialTick());
                if (tip != null && tip.distanceToSqr(light.eye) <= 48 * 48) {
                    EclipseArt.emitter(light, tip.subtract(light.eye), false, time, .19, .78 * fade);
                }
            }
            for (Pulse spark : sparks.values()) {
                EclipseArt.spark(light, spark.effect.beam(), time - spark.start);
            }
            for (Shot shot : shots.values()) {
                StaffBeam.Sight aim = shot.launch.sight();
                Vec3 center = aim.focus().subtract(light.eye);
                if (center.lengthSqr() > 48 * 48) continue;
                double age = time - shot.start;
                EclipseArt.ray(light, aim.sun(), false, age);
                EclipseArt.ray(light, aim.moon(), true, age);
                if (shot.bloom == null) continue;
                EclipseArt.eclipse(light, center, age);
                // Give collision corrections one tick of lead before presenting the moving heads.
                for (int i = 0; i < EclipseBloom.COUNT; i++) {
                    EclipseArt.petal(light, shot.bloom, i, age - 1, shot.end, shot.stopped[i],
                            (shot.hits & (1 << i)) != 0);
                }
            }
        } finally {
            light.finish();
            if (!particlePass) RenderSystem.depthMask(false);
        }
    }
}
