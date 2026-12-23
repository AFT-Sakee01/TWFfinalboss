package dev.twf.finalboss.weapon.shield;

import dev.twf.finalboss.client.RenderCompat;
import dev.twf.finalboss.weapon.shield.BucklerNetwork.Action;
import dev.twf.finalboss.weapon.shield.BucklerNetwork.Contacts;
import dev.twf.finalboss.weapon.shield.BucklerNetwork.Frame;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.core.registries.BuiltInRegistries;

@EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
public final class BucklerClient {
    private static final Map<Integer, View> VIEWS = new HashMap<>();
    private static final Map<Integer, Volley> FANS = new HashMap<>();
    private static final ArrayDeque<Burst> BURSTS = new ArrayDeque<>();
    private static int ticks;
    private static int cooldown;
    private static int flash;
    private static boolean held;

    static final class View {
        final Vec3[] history = new Vec3[8];
        Frame frame;
        int tick;
        int spin;
        final Vec3 normal;

        View(Frame start) {
            Arrays.fill(history, start.position());
            normal = start.motion().lengthSqr() > .001 ? start.motion().normalize() : new Vec3(0, 0, 1);
        }

        void anchor(Frame next) {
            frame = next;
            tick = ticks;
            history[0] = next.position();
        }

        void advance() {
            System.arraycopy(history, 0, history, 1, history.length - 1);
            int left = frame.remaining() - (ticks - tick);
            Vec3 step = frame.motion();
            if (left > 0 && left <= BucklerFlight.RETURN) {
                var owner = Minecraft.getInstance().level.getEntity(frame.owner());
                if (owner != null) step = owner.getEyePosition().subtract(history[1]).scale(1.0 / left);
            }
            if (left > 0 && (left > BucklerFlight.AFTER_TURN || left <= BucklerFlight.RETURN)) {
                history[0] = history[1].add(step);
            }
            spin++;
        }

        Vec3 at(int ago, float partial) {
            return history[ago + 1].lerp(history[ago], partial);
        }
    }

    static final class Volley {
        final MoonFan fan;
        final int birth = ticks;
        final float[] end = new float[MoonFan.COUNT];
        Volley(Frame launch) {
            fan = new MoonFan(launch.position(), launch.motion());
            Arrays.fill(end, MoonFan.LIFE);
        }
    }

    enum Flare { HIT, CUT, TURN, CATCH, PERFECT }
    record Burst(int owner, Vec3 pos, Flare kind, int birth) {}

    private static void burst(int owner, Vec3 pos, Flare kind) {
        if (BURSTS.size() >= 48) BURSTS.removeFirst();
        BURSTS.addLast(new Burst(owner, pos, kind, ticks));
    }

    @EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
    public static final class Models {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("twffinalboss", "mirror_buckler"));
                ItemProperties.register(item, ResourceLocation.fromNamespaceAndPath("twffinalboss", "blocking"),
                        (stack, level, entity, seed) -> entity != null && entity.getUseItem() == stack ? 1F : 0F);
                ItemProperties.register(item, ResourceLocation.fromNamespaceAndPath("twffinalboss", "away"),
                        (stack, level, entity, seed) -> {
                            View view = entity == null ? null : VIEWS.get(entity.getId());
                            if (view == null || view.frame.hand() < 0) return 0F;
                            InteractionHand hand = view.frame.hand() == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                            return entity.getItemInHand(hand) == stack ? 1F : 0F;
                        });
            });
        }
    }

    static void receive(Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.level.dimension().location().equals(frame.dimension())) return;
        if (frame.owner() == mc.player.getId()) {
            cooldown = frame.cooldown();
            if (frame.action() == Action.PERFECT) flash = 8;
        }
        int id = frame.owner();
        switch (frame.action()) {
            case FLY -> {
                VIEWS.computeIfAbsent(id, key -> new View(frame)).anchor(frame);
                if (frame.remaining() == BucklerFlight.AFTER_TURN) burst(id, frame.position(), Flare.TURN);
            }
            case CLEAR -> clearOwner(id);
            case CATCH, PERFECT -> {
                VIEWS.remove(id);
                boolean perfect = frame.action() == Action.PERFECT;
                burst(id, frame.position(), perfect ? Flare.PERFECT : Flare.CATCH);
                if (perfect) FANS.put(id, new Volley(frame));
            }
        }
    }

    static void receive(Contacts report) {
        var world = Minecraft.getInstance().level;
        if (world == null || !world.dimension().location().equals(report.dimension())) return;
        Volley volley = FANS.get(report.owner());
        if (volley != null) {
            for (MoonFan.Stop stop : report.stops()) volley.end[stop.lane()] = stop.time();
        }
        for (Vec3 hit : report.hits()) burst(report.owner(), hit, report.fan() ? Flare.CUT : Flare.HIT);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        held = mc.options.keyUse.isDown();
        if (cooldown > 0) cooldown--;
        if (flash > 0) flash--;
        // Stop rendering players who left tracking range mid-throw.
        VIEWS.values().removeIf(view -> ticks - view.tick > 7);
        for (View view : VIEWS.values()) view.advance();
        FANS.values().removeIf(volley -> ticks - volley.birth > MoonFan.LIFE + 4);
        while (!BURSTS.isEmpty() && ticks - BURSTS.peekFirst().birth > 8) BURSTS.removeFirst();
        ticks++;
    }

    @SubscribeEvent
    public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        Player player = Minecraft.getInstance().player;
        if (!event.isUseItem() || player == null || !VIEWS.containsKey(player.getId())
                || !(player.getItemInHand(event.getHand()).getItem() instanceof MirrorBucklerItem)) return;
        // Vanilla retries use every four ticks while held. Only a new press may
        // generate the normal use packet, whose arrival is timed by the server.
        if (held) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
        held = true;
    }

    @SubscribeEvent
    public static void releaseMouse(InputEvent.MouseButton.Post event) {
        if (event.getAction() == 0 && Minecraft.getInstance().options.keyUse.matchesMouse(event.getButton())) held = false;
    }

    @SubscribeEvent
    public static void releaseKey(InputEvent.Key event) {
        if (event.getAction() == 0 && Minecraft.getInstance().options.keyUse.matches(event.getKey(), event.getScanCode())) {
            held = false;
        }
    }

    @SubscribeEvent
    public static void preventBlock(PlayerInteractEvent.RightClickItem event) {
        // The vanilla use packet is already queued. Skip only the client-side
        // prediction, before LocalPlayer marks its hands as busy.
        if (event.getEntity().level().isClientSide && VIEWS.containsKey(event.getEntity().getId())
                && event.getItemStack().canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (VIEWS.isEmpty() && FANS.isEmpty() && BURSTS.isEmpty()) return;
        if (RenderCompat.deferWorldEffects(event, BucklerClient::draw)) return;
        BucklerRender.world(event, ticks, VIEWS.values(), FANS.values(), BURSTS);
    }

    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) return;
        View view = VIEWS.get(mc.player.getId());
        boolean equipped = mc.player.isHolding(stack -> stack.getItem() instanceof MirrorBucklerItem);
        if (view != null || flash > 0 || (equipped && cooldown > 0)) {
            BucklerRender.hud(event, view != null && view.frame.remaining() <= BucklerFlight.WINDOW, flash, cooldown);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) reset();
    }

    private static void clearOwner(int id) {
        VIEWS.remove(id);
        FANS.remove(id);
        BURSTS.removeIf(burst -> burst.owner == id);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player) clearOwner(event.getEntity().getId());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static void reset() {
        VIEWS.clear();
        FANS.clear();
        BURSTS.clear();
        held = false;
        cooldown = flash = 0;
    }
}
