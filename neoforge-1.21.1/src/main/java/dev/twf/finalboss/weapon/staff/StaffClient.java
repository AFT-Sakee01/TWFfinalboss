package dev.twf.finalboss.weapon.staff;

import dev.twf.finalboss.client.RenderCompat;
import dev.twf.finalboss.weapon.RelicRenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.core.registries.BuiltInRegistries;

@EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
public final class StaffClient {
    private static final int GOLD = 0xffffbd40;
    private static final int SILVER = 0xffc3dcff;
    private static StaffTrace.Focus focus;
    private static StaffBeam.Sight sight;
    private static boolean attacking;
    private static boolean using;

    private StaffClient() {}

    @EventBusSubscriber(modid = "twffinalboss", value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                StaffNetwork.onPreview = next -> {
                    focus = next;
                    if (next == null) sight = null;
                };
                StaffNetwork.onEffect = StaffEffects::receive;
                StaffNetwork.onLaunch = StaffEffects::launch;
                StaffNetwork.onStops = StaffEffects::stop;
                Item staff = BuiltInRegistries.ITEM.get(
                        ResourceLocation.fromNamespaceAndPath("twffinalboss", "eclipse_staff"));
                ItemProperties.register(staff, ResourceLocation.fromNamespaceAndPath("twffinalboss", "moon_out"),
                        (stack, level, holder, seed) -> sight != null && holder == Minecraft.getInstance().player
                                && holder != null && (holder.getMainHandItem() == stack
                                || holder.getOffhandItem() == stack) ? 1 : 0);
            });
        }
    }

    @SubscribeEvent
    public static void input(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        InteractionHand hand = event.getHand();
        if (player == null || player.isSpectator() || mc.gameMode == null
                || !(player.getItemInHand(hand).getItem() instanceof EclipseStaffItem staff)
                || (!event.isAttack() && !event.isUseItem())) return;

        // NeoForge fires this before block, entity and air interactions, including held-key repeats.
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isAttack()) {
            if (attacking) return;
            attacking = true;
            // Flush the current look in vanilla order. The custom request has no coordinates.
            player.connection.send(new ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), player.onGround()));
            StaffNetwork.requestSpark();
        } else {
            if (using) return;
            using = true;
            if (!player.getCooldowns().isOnCooldown(staff)) {
                // Vanilla useItem synchronizes the slot and rotation before Item.use.
                // No chest, button or mob interaction can eat a ground/target click.
                mc.gameMode.useItem(player, hand);
            }
        }
    }

    @SubscribeEvent
    public static void release(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && !mc.isPaused()) {
            StaffEffects.tick();
            // A new wall or a hand swap can change the beams while the target stays fixed.
            // Resolve once per tick, never per frame or once for every queued packet.
            if (focus != null) {
                LocalPlayer player = mc.player;
                if (!holding(mc)) {
                    sight = null;
                } else {
                    InteractionHand hand = player.getMainHandItem().getItem() instanceof EclipseStaffItem
                            ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                    sight = new StaffTrace(player).resolve(focus, hand);
                }
            }
        }
        if (!mc.options.keyAttack.isDown()) attacking = false;
        if (!mc.options.keyUse.isDown()) using = false;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) reset();
    }

    private static void reset() {
        StaffEffects.clear();
        focus = null;
        sight = null;
        attacking = using = false;
    }

    private static boolean holding(Minecraft mc) {
        return mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()
                && mc.player.isHolding(stack -> stack.getItem() instanceof EclipseStaffItem);
    }

    @SubscribeEvent
    public static void lines(RenderLevelStageEvent event) {
        if (sight == null && StaffEffects.empty()) return;
        if (RenderCompat.deferWorldEffects(event, StaffClient::lines)) return;
        StaffEffects.render(event, sight);
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (sight == null || !holding(mc)) return;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderCompat.drawingOverlay() ? RelicRenderTarget.OVERLAY_LINES : RenderType.lines();
        VertexConsumer lines = buffers.getBuffer(type);
        dashes(lines, pose, camera, sight.sun(), GOLD);
        dashes(lines, pose, camera, sight.moon(), SILVER);
        buffers.endBatch(type);
    }

    private static void dashes(VertexConsumer lines, PoseStack.Pose pose, Vec3 camera, StaffBeam beam, int color) {
        Vec3 start = beam.from().subtract(camera);
        Vec3 delta = beam.to().subtract(beam.from());
        Vec3 unit = delta.normalize();
        double length = delta.length();
        for (double offset = 0; offset < length - 0.001; offset += 0.48) {
            vertex(lines, pose, start.add(unit.scale(offset)), unit, color);
            vertex(lines, pose, start.add(unit.scale(Math.min(length, offset + 0.32))), unit, color);
        }
    }

    private static void vertex(VertexConsumer lines, PoseStack.Pose pose, Vec3 pos, Vec3 unit, int color) {
        lines.addVertex(pose.pose(), (float) pos.x, (float) pos.y, (float) pos.z)
                .setColor(color).setNormal(pose, (float) unit.x, (float) unit.y, (float) unit.z);
    }

    @SubscribeEvent
    public static void reticle(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.CROSSHAIR.equals(event.getName())) return;
        Minecraft mc = Minecraft.getInstance();
        if (sight == null || !holding(mc) || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
        GuiGraphics gui = event.getGuiGraphics();
        int x = gui.guiWidth() / 2, y = gui.guiHeight() / 2;
        int gap = sight.aligned() ? 0 : 4;
        crescent(gui, x - gap, y, -1, GOLD);
        crescent(gui, x + gap, y, 1, SILVER);
    }

    private static void crescent(GuiGraphics gui, int x, int y, int side, int color) {
        for (int row = -10; row <= 10; row++) {
            int edge = (int) Math.round(Math.sqrt(100 - row * row));
            int inside = Math.max(0, edge - (Math.abs(row) < 6 ? 1 : 0));
            if (Math.abs(row) >= 9) inside = Math.abs(row) == 10 ? 0 : 4;
            if (Math.abs(row) == 10) edge = 3;
            int a = x + side * inside, b = x + side * edge;
            gui.fill(Math.min(a, b), y + row, Math.max(a, b) + 1, y + row + 1, color);
        }
    }
}
