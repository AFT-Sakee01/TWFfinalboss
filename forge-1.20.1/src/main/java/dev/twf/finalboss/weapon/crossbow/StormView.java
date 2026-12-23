package dev.twf.finalboss.weapon.crossbow;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.twf.finalboss.client.RenderCompat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
public final class StormView {
    private static final Map<UUID, StormView> VIEWS = new LinkedHashMap<>();
    private static ClientLevel world;
    private static long ticks;

    private record Flash(Vec3 point, long birth, boolean grounded) {}
    private static final class Dart {
        final StormPattern.Flight flight;
        final Vec3 muzzle;
        double end;

        Dart(StormPattern.Flight flight, Vec3 muzzle) {
            this.flight = flight;
            this.muzzle = muzzle;
            end = flight.end();
        }
    }

    private final List<Flash> flashes = new ArrayList<>();
    private final List<Dart> fan = new ArrayList<>();
    private StormPattern cage;
    private Dart bolt;
    private long shot, armed = -1, pulse = -1, updated;
    private long offset = Long.MAX_VALUE;

    private static void level(ClientLevel current) {
        if (world != current) {
            world = current;
            VIEWS.clear();
        }
    }

    static void receive(StormNetwork.Signal signal) {
        level(Minecraft.getInstance().level);
        if (world == null || !signal.dimension().equals(world.dimension().location())) return;
        if (signal.event() == StormNetwork.Event.CLEAR) {
            VIEWS.remove(signal.id());
            return;
        }
        if (VIEWS.size() >= 32 && !VIEWS.containsKey(signal.id())) VIEWS.remove(VIEWS.keySet().iterator().next());
        VIEWS.computeIfAbsent(signal.id(), ignored -> new StormView()).apply(signal);
    }

    private void apply(StormNetwork.Signal signal) {
        updated = ticks;
        // Keep coalesced packets on one server timeline, bounding drift during low server TPS.
        long time = signal.time();
        long delta = ticks - time;
        offset = Math.max(delta - 2, Math.min(offset, delta));
        var points = signal.points();
        switch (signal.event()) {
            case FIRE -> {
                shot = time;
                bolt = new Dart(StormPattern.Flight.bolt(points.get(0), points.get(1)), points.get(2));
            }
            case STOP -> {
                if (bolt != null) bolt.end = bolt.flight.timeAt(points.get(0));
                if (signal.flags() != 0) flashes.add(new Flash(points.get(0), time, false));
            }
            case PINS, ARM, PULSE -> {
                for (Vec3 p : points) {
                    if (cage == null || !cage.pins().contains(p)) flashes.add(new Flash(p, time, true));
                }
                cage = new StormPattern(points, signal.flags());
                if (signal.event() == StormNetwork.Event.ARM && armed == -1) armed = time;
                if (signal.event() == StormNetwork.Event.PULSE) {
                    pulse = time;
                    fan.clear();
                    for (var path : cage.flights()) fan.add(new Dart(path, null));
                }
            }
            case IMPACTS -> {
                int index = 0;
                for (int i = 0; i < fan.size(); i++) {
                    if ((signal.flags() & (1 << i)) == 0) continue;
                    Vec3 point = points.get(index++);
                    Dart dart = fan.get(i);
                    dart.end = dart.flight.timeAt(point);
                    flashes.add(new Flash(point, time, false));
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) level(null);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        level(mc.level);
        if (world == null || mc.isPaused()) return;
        ++ticks;
        VIEWS.values().removeIf(view -> ticks - view.updated > 44
                || view.pulse >= 0 && ticks - view.offset - view.pulse > StormPattern.MAX_TICKS + 8);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (VIEWS.isEmpty() || world != Minecraft.getInstance().level) return;
        boolean particlePass = RenderCompat.useParticlePass();
        if (event.getStage() != (particlePass ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        // Only the weather pass already has the view rotation in RenderSystem.
        StormArt art = new StormArt(event.getCamera(), particlePass ? event.getPoseStack() : new PoseStack());
        double now = ticks + event.getPartialTick();
        try {
            for (StormView view : VIEWS.values()) view.draw(art, now - view.offset);
        } finally {
            art.finish();
            if (!particlePass) RenderSystem.depthMask(false);
        }
    }

    private void draw(StormArt art, double now) {
        if (bolt != null) art.dart(bolt.flight, bolt.muzzle, now - shot, bolt.end);
        for (Flash flash : flashes) {
            if (now - flash.birth < 9) art.impact(flash.point, now - flash.birth, flash.grounded);
        }
        if (cage == null) return;
        double age = pulse < 0 ? -1 : now - pulse;
        if (age < 7) art.cage(cage, now, armed < 0 ? -1 : now - armed, age);
        for (Dart dart : fan) art.dart(dart.flight, null, age, dart.end);
    }
}
