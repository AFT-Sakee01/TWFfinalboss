package dev.twf.finalboss.weapon.greatsword;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class HoofGameTests {
    private static ServerPlayer player(GameTestHelper h) {
        var level = h.getLevel();
        UUID id = UUID.randomUUID();
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(id, "Hoof" + id.toString().substring(0, 8)), ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        Vec3 pos = h.absoluteVec(new Vec3(5.5, 1, 5.5));
        p.moveTo(pos.x, pos.y, pos.z, 0, 0);
        p.setOnGround(true);
        level.addNewPlayer(p);
        var sword = BuiltInRegistries.ITEM.get(ResourceLocation.parse("twffinalboss:hoof_greatsword"));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(sword));
        h.assertTrue(HoofCollision.grounded(p), "Initial ground missing at " + h.relativeVec(p.position()));
        use(p);
        return p;
    }

    private static void use(ServerPlayer p) {
        p.getMainHandItem().use(p.level(), p, InteractionHand.MAIN_HAND);
    }

    private static Creeper target(GameTestHelper h, double x, double z) {
        Creeper mob = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(x, 1, z));
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        mob.setHealth(40);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return mob;
    }

    @GameTest(template = "arena")
    public static void hoofFold(GameTestHelper h) {
        ServerPlayer p = player(h);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 32) {
                p.setDeltaMovement(0, -0.0784, 0);
                p.setPos(h.absoluteVec(new Vec3(5.5 + Math.min(t, 32 - t) * 0.25, 1, 5.5)));
                p.setOnGround(true);
            }
            p.doTick();
            if (t == 33) {
                use(p);
                h.assertTrue(p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "No cooldown");
                // Spawn after recording so neither walking pass can push the test mob off the path.
                var mob = target(h, 7.5, 5.5);
                h.runAtTickTime(49, () -> h.assertTrue(mob.getHealth() == 18, "First pass missed"));
                h.runAtTickTime(65, () -> {
                    h.assertTrue(mob.getHealth() == 18, "Second pass hit twice, health=" + mob.getHealth());
                    h.succeed();
                });
            }
        });
    }

    private static void door(GameTestHelper h, int x, int z, Direction direction, boolean open) {
        var lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, direction)
                .setValue(DoorBlock.OPEN, open);
        BlockPos base = h.absolutePos(new BlockPos(x, 1, z));
        h.getLevel().setBlock(base, lower, 2);
        h.getLevel().setBlock(base.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
    }

    @GameTest(template = "arena")
    public static void hoofDoors(GameTestHelper h) {
        ServerPlayer p = player(h);
        door(h, 9, 5, Direction.EAST, true);
        door(h, 10, 6, Direction.SOUTH, false);
        var near = target(h, 12.5, 6.35);
        var far = target(h, 7.5, 6.35);
        var lateral = target(h, 10.5, 6.49);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 32) p.setPos(p.position().add(0.25, 0, 0));
            p.doTick();
            if (t == 33) use(p);
            if (t == 38) door(h, 9, 5, Direction.EAST, false);
            if (t == 42) h.assertTrue(near.getHealth() == 40, "Premature hit");
            if (t == 65) {
                h.assertTrue(near.getHealth() == 18, "Missing hit on approach");
                h.assertTrue(far.getHealth() == 40, "Passed through closed door");
                h.assertTrue(lateral.getHealth() == 40, "Hit through side door");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void hoofTeleport(GameTestHelper h) {
        ServerPlayer p = player(h);
        var sword = p.getMainHandItem().getItem();
        var mob = target(h, 8.5, 6.25);
        NeoForge.EVENT_BUS.post(new EntityTeleportEvent.TeleportCommand(p, p.getX() + 0.4, p.getY(), p.getZ()));
        h.assertTrue(p.getCooldowns().isOnCooldown(sword), "Short teleport ignored");
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            p.doTick();
            if (t == 18) h.assertTrue(p.getCooldowns().isOnCooldown(sword), "Early retry");
            if (t == 20) {
                h.assertFalse(p.getCooldowns().isOnCooldown(sword), "Retry locked");
                use(p);
                p.setPos(p.position().add(8, 0, 0));
            }
            if (t == 22) h.assertTrue(p.getCooldowns().isOnCooldown(sword), "Discontinuity ignored");
            if (t == 52) {
                h.assertFalse(p.getCooldowns().isOnCooldown(sword), "Bad route spent a charge");
                h.assertTrue(mob.getHealth() == 40, "Teleport generated a hit");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena", timeoutTicks = 110)
    public static void hoofTimeout(GameTestHelper h) {
        ServerPlayer p = player(h);
        var sword = p.getMainHandItem().getItem();
        var mob = target(h, 7.5, 6.35);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 16) p.setPos(p.position().add(0.25, 0, 0));
            p.doTick();
            if (t == 4) {
                h.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 22, "Attack damage");
                h.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - 0.9) < 0.001, "Attack speed");
            }
            if (t == 17) {
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(sword));
            }
            if (t == 58) h.assertFalse(p.getCooldowns().isOnCooldown(sword), "Early cooldown");
            if (t == 62) h.assertTrue(p.getCooldowns().isOnCooldown(sword), "Timeout missing after swap");
            if (t == 68) h.assertTrue(mob.getHealth() == 40, "Hit before launch");
            if (t == 82) {
                h.assertTrue(mob.getHealth() == 24, "Expected 16 damage");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void hoofShortRoute(GameTestHelper h) {
        ServerPlayer p = player(h);
        var sword = p.getMainHandItem().getItem();
        var mob = target(h, 7.5, 6.35);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 15) p.setPos(p.position().add(0.25, 0, 0));
            p.doTick();
            if (t == 16) use(p);
            if (t == 35) h.assertTrue(p.getCooldowns().isOnCooldown(sword), "Missing retry delay");
            if (t == 36) {
                h.assertFalse(p.getCooldowns().isOnCooldown(sword), "Retry delayed over 1s");
                h.assertTrue(mob.getHealth() == 40, "3.75 blocks generated damage");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void hoofForkFlanks(GameTestHelper h) {
        ServerPlayer p = player(h);
        // Walk east four blocks. The two crests leave (9.5, 5.5) heading northwest and southwest.
        var first = target(h, 8.25, 6.75);
        var behind = target(h, 7.35, 7.65);
        var blocked = target(h, 7.55, 3.55);
        var lane = target(h, 9.10, 6.35);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 16) p.setPos(h.absoluteVec(new Vec3(5.5 + .25 * t, 1, 5.5)));
            p.doTick();
            if (t == 17) use(p);
            if (t == 27) {
                h.assertTrue(first.getHealth() == 40, "Blade hit before travel");
                // Add a block after launch to exercise the per-tick recheck, not the initial clip.
                h.getLevel().setBlock(h.absolutePos(new BlockPos(8, 1, 4)), Blocks.STONE.defaultBlockState(), 2);
            }
            if (t == 40) {
                h.assertTrue(first.getHealth() == 34, "Expected one 6-point flank hit");
                h.assertTrue(behind.getHealth() == 40, "Blade pierced the first target");
                h.assertTrue(blocked.getHealth() == 40, "Blade crossed a new wall");
                h.assertTrue(lane.getHealth() == 24, "Blade stole or stacked with the direct strike");
                h.succeed();
            }
        });
    }
}
