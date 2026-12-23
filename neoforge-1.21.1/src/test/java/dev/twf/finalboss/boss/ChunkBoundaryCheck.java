package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.weapon.crossbow.StormCrossbowItem;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Only used by KnightBattleSmoke in its freshly created flat world. */
@EventBusSubscriber(modid = TwfFinalBoss.ID, value = Dist.CLIENT)
public final class ChunkBoundaryCheck {
    static final boolean ENABLED = Boolean.getBoolean("twffinalboss.chunkBoundaryCheck");
    private static ChunkBoundaryCheck active;
    private final BlockPos seam;
    private volatile int targetId = -1;
    private volatile RuntimeException failure;
    private enum Phase { WEST, EAST, AIM, SHOT }
    private Phase phase = Phase.WEST;
    private int elapsed, stable;
    private boolean captured;

    ChunkBoundaryCheck(Minecraft mc) {
        if (!ENABLED || !KnightBattleSmoke.ownWorld(mc.getSingleplayerServer()))
            throw new IllegalStateException("Expected a temporary test world");
        seam = new BlockPos((mc.player.getBlockX() + 8) & ~15, mc.player.getBlockY(),
                (mc.player.getBlockZ() & ~15) + 5);
        mc.options.hideGui = true;
        active = this;
        queue(mc, player -> {
            var level = player.serverLevel();
            level.setDayTime(6000);
            // The two floor shades mark the exact boundary in the screenshots.
            for (int x = -5; x < 5; x++) for (int z = -2; z <= 6; z++)
                level.setBlockAndUpdate(seam.offset(x, -1, z),
                        (x < 0 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_ANDESITE).defaultBlockState());
            var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH);
            level.setBlockAndUpdate(seam.west(), chest);
            level.setBlockAndUpdate(seam, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
            level.setBlockAndUpdate(seam.east(2), chest);
            verify(level, null);
            position(player, false);
        });
    }

    private void queue(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(id);
                if (!KnightBattleSmoke.ownWorld(server) || player == null || !player.isCreative()
                        || !player.hasPermissions(2) || player.level().dimension() != Level.OVERWORLD)
                    throw new IllegalStateException("Unexpected boundary test player");
                action.accept(player);
            } catch (RuntimeException e) {
                failure = e;
            }
        });
    }

    private Vec3 view(boolean east) {
        return Vec3.atLowerCornerOf(seam).add(east ? 2.5 : -2.5, 0, 5.5);
    }

    private void position(ServerPlayer player, boolean east) {
        var at = view(east);
        player.connection.teleport(at.x, at.y, at.z, 180, 12);
    }

    private void target(ServerPlayer player) {
        var level = player.serverLevel();
        var creeper = EntityType.CREEPER.create(level);
        creeper.setSilent(true);
        creeper.setNoAi(true);
        creeper.setPersistenceRequired();
        creeper.setPos(view(true).add(-9, 0, 0));
        if (!level.addFreshEntity(creeper)) throw new IllegalStateException("Missing cross-chunk target");
        KnightRangeDemo.equip(player);
        targetId = creeper.getId();
    }

    boolean tick(Minecraft mc) {
        if (failure != null) throw failure;
        if (!KnightBattleSmoke.ownWorld(mc.getSingleplayerServer()) || mc.level.dimension() != Level.OVERWORLD)
            throw new IllegalStateException("Lost boundary test world");
        if (++elapsed > 400) throw new IllegalStateException("Boundary test timed out during " + phase);
        if (phase == Phase.WEST || phase == Phase.EAST) {
            if (mc.player.position().distanceToSqr(view(phase == Phase.EAST)) > .01 || !mc.player.onGround()
                    || mc.level.getBlockEntity(seam.west()) == null || mc.level.getBlockEntity(seam) == null
                    || mc.level.getBlockEntity(seam.east(2)) == null) return false;
            mc.player.lookAt(Anchor.EYES, Vec3.atCenterOf(seam).add(.2, 0, 0));
            stable++;
            if (!captured) return false;
            stable = 0;
            captured = false;
            if (phase == Phase.WEST) {
                phase = Phase.EAST;
                queue(mc, player -> position(player, true));
            } else {
                phase = Phase.AIM;
                queue(mc, this::target);
            }
        } else if (mc.level.getEntity(targetId) instanceof Creeper target) {
            var inventory = mc.player.getInventory();
            var bow = inventory.getItem(3);
            if (!(bow.getItem() instanceof StormCrossbowItem)) return false;
            inventory.selected = 3;
            mc.player.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
            if (phase == Phase.AIM && ++stable >= 10) {
                if (mc.player.getX() <= seam.getX() || target.getX() >= seam.getX())
                    throw new IllegalStateException("Bolt must cross the X boundary");
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                phase = Phase.SHOT;
                stable = 0;
            } else if (phase == Phase.SHOT) {
                if (mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
                stable++;
                var bolts = bow.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
                if (captured && target.getHealth() == 8 && bolts.getItems().size() == 2) {
                    active = null;
                    LogUtils.getLogger().info("Chunk boundary check passed at X={} with both chest views and storm bolt hit for 12", seam.getX());
                    return true;
                }
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        if (active != null) event.setFOV(43);
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        var check = active;
        if (check == null || check.captured || check.failure != null || check.phase == Phase.AIM
                || check.stable < (check.phase == Phase.SHOT ? 3 : 24)) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null || mc.level == null
                || !KnightBattleSmoke.ownWorld(mc.getSingleplayerServer())) return;
        try {
            if (check.phase != Phase.SHOT) check.verify(mc.level, mc);
            var file = mc.gameDirectory.toPath().resolve("boundary-" + check.phase.name().toLowerCase(java.util.Locale.ROOT) + ".png");
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(file.toFile());
            }
            LogUtils.getLogger().info("Boundary view {} camera={} seam={}", file, mc.gameRenderer.getMainCamera().getPosition(), check.seam);
            check.captured = true;
        } catch (IOException | RuntimeException e) {
            check.failure = new IllegalStateException("Boundary view " + check.phase, e);
        }
    }

    private void verify(Level level, Minecraft client) {
        checkChest(level, client, seam.west(), ChestType.RIGHT);
        checkChest(level, client, seam, ChestType.LEFT);
        checkChest(level, client, seam.east(2), ChestType.SINGLE);
        if (client != null && ModList.get().isLoaded("remixchunkfix")) verifyRecovery(level);
    }

    private void verifyRecovery(Level level) {
        var west = level.getBlockEntity(seam.west());
        var east = level.getBlockEntity(seam);
        var single = level.getBlockEntity(seam.east(2));
        try {
            var recovery = Class.forName("dev.sakee.remixfix.ChestRecovery");
            var partner = recovery.getMethod("partner", Object.class);
            if (partner.invoke(null, west) != east || partner.invoke(null, east) != west
                    || partner.invoke(null, single) != null)
                throw new IllegalStateException("Wrong recovered chest partner at " + seam);
            var begin = recovery.getMethod("begin", Object.class);
            var captured = recovery.getMethod("captured", Object.class);
            var submit = recovery.getMethod("submitMissing", Object.class, Consumer.class);
            var render = recovery.getMethod("renderHalf", Object.class, Object.class, Object.class);
            Object owner = new Object();
            // Simulate one culled chunk at a time, then a frame where both halves were captured.
            for (var hidden : new BlockPos[]{seam.west(), seam, null}) {
                begin.invoke(null, owner);
                if (!seam.west().equals(hidden)) captured.invoke(null, west);
                if (!seam.equals(hidden)) captured.invoke(null, east);
                captured.invoke(null, single);
                var requests = new ArrayList<Object>();
                submit.invoke(null, owner, (Consumer<Object>) requests::add);
                if (hidden == null) {
                    if (!requests.isEmpty()) throw new IllegalStateException("Duplicate chest recovery");
                    continue;
                }
                var expected = level.getBlockEntity(hidden);
                if (requests.size() != 1 || requests.getFirst() != expected)
                    throw new IllegalStateException("Missing or duplicate chest recovery at " + hidden);
                verifyMesh(hidden, expected.getBlockState().getValue(ChestBlock.TYPE), buffers -> {
                    try {
                        render.invoke(null, expected, new PoseStack(), buffers);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Failed to render recovered half at " + hidden, e);
                    }
                });
            }
            LogUtils.getLogger().info("ChestRecovery verified both culled halves, no duplicate or single chest at {}", seam);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot verify ChestRecovery", e);
        }
    }

    private static void checkChest(Level level, Minecraft mc, BlockPos pos, ChestType type) {
        var state = level.getBlockState(pos);
        if (!state.is(Blocks.CHEST) || state.getValue(ChestBlock.TYPE) != type
                || state.getValue(ChestBlock.FACING) != Direction.SOUTH
                || !(level.getBlockEntity(pos) instanceof ChestBlockEntity chest) || !chest.getBlockPos().equals(pos)
                || level.getChunkAt(pos).getBlockEntity(pos) != chest)
            throw new IllegalStateException("Wrong block entity at " + pos + ": " + state);
        var container = ChestBlock.getContainer((ChestBlock) Blocks.CHEST, state, level, pos, false);
        if (container == null || container.getContainerSize() != (type == ChestType.SINGLE ? 27 : 54))
            throw new IllegalStateException("Wrong chest size at " + pos);
        if (mc == null) return;
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(chest);
        if (renderer == null || !renderer.shouldRender(chest, mc.gameRenderer.getMainCamera().getPosition()))
            throw new IllegalStateException("Chest cannot render at " + pos);
        // The official renderer intercepts dispatcher.render to submit real scene objects.
        // Exercise the same registered renderer directly so these checks never double-submit.
        verifyMesh(pos, type, buffers -> renderer.render(chest, 0, new PoseStack(), buffers,
                LevelRenderer.getLightColor(level, pos), OverlayTexture.NO_OVERLAY));
    }

    private static void verifyMesh(BlockPos pos, ChestType type, Consumer<MultiBufferSource> draw) {
        // Measure the closed model. The two inner faces must touch exactly at X=16n.
        var format = DefaultVertexFormat.NEW_ENTITY;
        try (var storage = new ByteBufferBuilder(4096)) {
            var buffer = new BufferBuilder(storage, VertexFormat.Mode.QUADS, format);
            draw.accept(layer -> buffer);
            try (var mesh = buffer.buildOrThrow()) {
                if (mesh.drawState().vertexCount() != 72) throw new IllegalStateException("Incomplete chest at " + pos);
                var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
                float min = 1, max = 0;
                for (int i = 0; i < 72; i++) {
                    float x = bytes.getFloat(i * format.getVertexSize());
                    min = Math.min(min, x);
                    max = Math.max(max, x);
                }
                if (min != (type == ChestType.LEFT ? 0 : 1 / 16f) || max != (type == ChestType.RIGHT ? 1 : 15 / 16f))
                    throw new IllegalStateException("Chest extent " + min + ".." + max + " at " + pos);
            }
        }
        if (ModList.get().isLoaded("rtx_remix_renderer") || Boolean.getBoolean("twffinalboss.remixProviderCheck"))
            officialCapture(pos, draw);
    }

    private static void officialCapture(BlockPos pos, Consumer<MultiBufferSource> draw) {
        try {
            String pkg = "com.nvidia.rtxremix.minecraft.entity.";
            var provider = Class.forName(pkg + "RemixVertexConsumerProvider");
            var context = Class.forName(pkg + "EntityRenderContext");
            var buffers = (MultiBufferSource) provider.getConstructor().newInstance();
            var ctx = context.getMethod("get").invoke(null);
            context.getMethod("begin", boolean.class).invoke(ctx, true);
            try {
                provider.getMethod("beginEntity").invoke(buffers);
                provider.getMethod("setBlockOrigin", BlockPos.class).invoke(buffers, pos);
                draw.accept(buffers);
                var layers = (List<?>) provider.getMethod("endEntity").invoke(buffers);
                int count = 0;
                for (var layer : layers) {
                    count += (int) layer.getClass().getMethod("vertexCount").invoke(layer);
                    // With NVIDIA's CuboidMixin, rigid geometry is recorded by reference.
                    var consumer = layer.getClass().getMethod("consumer").invoke(layer);
                    int parts = (int) consumer.getClass().getMethod("getPartCount").invoke(consumer);
                    for (int part = 0; part < parts; part++) {
                        var sides = (Object[]) consumer.getClass().getMethod("getPartSides", int.class).invoke(consumer, part);
                        if (sides != null) count += sides.length * 4;
                    }
                }
                if (count != 72) throw new IllegalStateException("Remix captured " + count + " vertices at " + pos);
                LogUtils.getLogger().info("Official RTX Remix provider captured {} vertices at {}", count, pos);
            } finally {
                context.getMethod("end").invoke(ctx);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Remix chest capture failed", e);
        }
    }
}
