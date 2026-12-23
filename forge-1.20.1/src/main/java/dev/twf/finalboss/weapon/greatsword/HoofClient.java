package dev.twf.finalboss.weapon.greatsword;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.twf.finalboss.client.RenderCompat;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = HoofGreatswordItem.MOD_ID, value = Dist.CLIENT)
public final class HoofClient {
    private record Trail(HoofRoute route, long created, boolean returning, long[] prints) {
        double remaining(double time) {
            // Time sync can move the local game clock backwards. Never replay beyond the last print.
            double age = Math.max(0, time - created);
            return returning ? Math.max(0, route.length() - age * HoofRoute.SPEED) : route.length();
        }

        void append(Vec3 point, long tick) {
            int previous = (int) Math.floor(route.length() * 2 + 1e-7);
            route.append(point);
            for (int i = previous + 1; i <= route.length() * 2 + 1e-7; i++) prints[i] = tick;
        }
    }

    private record Shot(UUID owner, HoofBlade blade) {}
    private record Burst(UUID owner, HoofSync.Kind kind, Vec3 point, long tick) {}
    private static final Map<UUID, Trail> TRAILS = new HashMap<>();
    private static final ArrayDeque<Shot> SHOTS = new ArrayDeque<>();
    private static final ArrayDeque<Burst> BURSTS = new ArrayDeque<>();
    private static final RandomSource SPARKS = RandomSource.create();
    private static boolean useHeld;

    private HoofClient() {}

    @Mod.EventBusSubscriber(modid = HoofGreatswordItem.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                HoofSync.onFrame = HoofClient::receive;
                Item sword = ForgeRegistries.ITEMS.getValue(
                        ResourceLocation.fromNamespaceAndPath(HoofGreatswordItem.MOD_ID, "hoof_greatsword"));
                if (sword instanceof HoofGreatswordItem) {
                    ItemProperties.register(sword,
                            ResourceLocation.fromNamespaceAndPath(HoofGreatswordItem.MOD_ID, "hoofprints"),
                            (stack, level, holder, seed) -> {
                                Trail trail = holder == null ? null : TRAILS.get(holder.getUUID());
                                return trail == null ? 0F
                                        : HoofRoute.marks(trail.remaining(holder.level().getGameTime())) * 0.25F;
                            });
                }
            });
        }
    }

    private static void receive(HoofSync.Frame frame) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(frame.dimension())) return;
        UUID id = frame.owner();
        long tick = Math.min(frame.tick(), level.getGameTime());
        var points = frame.points();
        switch (frame.kind()) {
            case CLEAR -> {
                remove(id);
                BURSTS.removeIf(b -> b.owner.equals(id));
            }
            case POINT -> {
                Trail trail = TRAILS.get(id);
                if (trail != null && !trail.returning) {
                    int marks = HoofRoute.marks(trail.route.length());
                    trail.append(points.get(0), tick);
                    if (HoofRoute.marks(trail.route.length()) > marks) sparks(level, points.get(0), 6);
                }
            }
            case START, RIDE -> {
                // RIDE includes all bends, even for clients that started tracking midway through recording.
                HoofRoute route = new HoofRoute(points.get(0));
                for (int i = 1; i < points.size(); i++) route.append(points.get(i));
                boolean riding = frame.kind() == HoofSync.Kind.RIDE;
                TRAILS.put(id, new Trail(route, tick, riding, new long[(int) (HoofRoute.LIMIT * 2) + 1]));
                if (riding) burst(id, frame.kind(), route.last(), tick);
            }
            case FORK -> {
                for (int i = 0; i < 2; i++) {
                    if (SHOTS.size() >= 96) SHOTS.removeFirst();
                    SHOTS.addLast(new Shot(id, new HoofBlade(frame.blade() + i, tick, points.get(0), points.get(i + 1))));
                }
                burst(id, frame.kind(), points.get(0), tick);
            }
            case SEAL, FINISH, BLOCK, HIT -> {
                if (frame.blade() >= 0) {
                    SHOTS.removeIf(s -> s.owner.equals(id) && s.blade.id() == frame.blade());
                } else if (frame.kind() == HoofSync.Kind.BLOCK || frame.kind() == HoofSync.Kind.FINISH) {
                    remove(id);
                    sparks(level, points.get(0), frame.kind() == HoofSync.Kind.BLOCK ? 18 : 10);
                } else if (frame.kind() == HoofSync.Kind.HIT) {
                    sparks(level, points.get(0).add(0, -.68, 0), 9);
                }
                burst(id, frame.kind(), points.get(0), tick);
            }
        }
    }

    // Reuse the route and confirmed contacts instead of sending a second vanilla particle packet.
    private static void sparks(ClientLevel level, Vec3 point, int count) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.position().distanceToSqr(point) > 32 * 32) return;
        for (int i = 0; i < count; i++) {
            level.addParticle(ParticleTypes.WAX_ON, point.x + SPARKS.nextGaussian() * .23,
                    point.y + .3 + SPARKS.nextGaussian() * .25, point.z + SPARKS.nextGaussian() * .23,
                    SPARKS.nextGaussian() * .04, SPARKS.nextGaussian() * .04, SPARKS.nextGaussian() * .04);
        }
    }

    private static void burst(UUID id, HoofSync.Kind kind, Vec3 point, long tick) {
        if (BURSTS.size() >= 96) BURSTS.removeFirst();
        BURSTS.addLast(new Burst(id, kind, point, tick));
    }

    private static void remove(UUID id) {
        TRAILS.remove(id);
        SHOTS.removeIf(s -> s.owner.equals(id));
    }

    private static boolean empty() {
        return TRAILS.isEmpty() && BURSTS.isEmpty() && SHOTS.isEmpty();
    }

    // Vanilla repeats use every four ticks when held. Only a fresh press should sheathe the sword.
    @SubscribeEvent
    public static void input(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (!event.isUseItem() || player == null
                || !(player.getItemInHand(event.getHand()).getItem() instanceof HoofGreatswordItem)) return;
        if (useHeld) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
        useHeld = true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyUse.isDown()) useHeld = false;
        if (mc.level == null || empty()) return;
        long now = mc.level.getGameTime();
        SHOTS.removeIf(s -> now - s.blade.launch() >= s.blade.duration() + 4 || mc.level.getPlayerByUUID(s.owner) == null);
        BURSTS.removeIf(b -> now - b.tick >= 10 || mc.level.getPlayerByUUID(b.owner) == null);
        TRAILS.entrySet().removeIf(entry -> {
            Trail trail = entry.getValue();
            if (now - trail.created > HoofRun.RECORD_TICKS + HoofRun.DELAY_TICKS + 10
                    || mc.level.getPlayerByUUID(entry.getKey()) == null) return true;
            if (trail.returning) {
                double distance = trail.remaining(now);
                if (distance <= 0) return true;
                if (!mc.isPaused() && now % 3 == 0) sparks(mc.level, trail.route.at(distance), 3);
            }
            return false;
        });
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) reset();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static void reset() {
        TRAILS.clear();
        SHOTS.clear();
        BURSTS.clear();
        useHeld = false;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (empty()) return;
        boolean particlePass = RenderCompat.useParticlePass();
        if (event.getStage() != (particlePass ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_WEATHER)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double time = mc.level.getGameTime() + (double) event.getPartialTick();
        // Only the weather pass already has the view rotation in RenderSystem.
        PoseStack pose = particlePass ? event.getPoseStack() : new PoseStack();
        try (HoofLight light = new HoofLight(event.getCamera(), pose)) {
            HoofRenderer renderer = new HoofRenderer(pose, light, time);
            for (Trail trail : TRAILS.values()) {
                renderer.draw(trail.route, trail.remaining(time), trail.returning, trail.prints);
            }
            for (Shot shot : SHOTS) renderer.blade(shot.blade);
            for (Burst burst : BURSTS) renderer.burst(burst.point, burst.kind, time - burst.tick);
        } finally {
            if (!particlePass) RenderSystem.depthMask(false);
        }
    }
}
