package dev.twf.finalboss.weapon.bell;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class BellGameTests {
    private static ServerPlayer player(GameTestHelper h, String name, double x, double z) {
        var level = h.getLevel();
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        Vec3 feet = h.absoluteVec(new Vec3(x, 1, z));
        p.moveTo(feet.x, feet.y, feet.z, 0, 0);
        p.setOnGround(true);
        level.addNewPlayer(p);
        var id = ResourceLocation.fromNamespaceAndPath("twffinalboss", "four_riders_bell");
        p.setItemInHand(OFF_HAND, new ItemStack(BuiltInRegistries.ITEM.get(id)));
        return p;
    }

    private static Creeper enemy(GameTestHelper h, double x, double z) {
        var mob = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(x, 1, z));
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setHealth(60);
        mob.setNoGravity(true);
        mob.setNoAi(true);
        return mob;
    }

    private static boolean use(ServerPlayer p, Creeper target) {
        p.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
        return p.getOffhandItem().use(p.level(), p, OFF_HAND).getResult().consumesAction();
    }

    private static void call(GameTestHelper h, ServerPlayer p, Creeper target) {
        h.assertTrue(WeaponCombat.canHit(p, target), "Test target protected");
        h.assertTrue(use(p, target), "Cast failed from " + p.getEyePosition() + " to " + target.getBoundingBox()
                + ", look " + p.getLookAngle() + ", visible " + p.hasLineOfSight(target));
        h.assertTrue(p.getCooldowns().isOnCooldown(p.getOffhandItem().getItem()), "Missing cooldown");
    }

    private static void damage(GameTestHelper h, Creeper target, float expected) {
        float amount = 60 - target.getHealth();
        h.assertTrue(Math.abs(amount - expected) < 0.01F, "Tick " + h.getTick() + " expected " + expected
                + " damage, got " + amount + " at " + h.relativeVec(target.position())
                + " last=" + target.getLastDamageSource());
    }

    @GameTest(template = "arena")
    public static void allyLethal(GameTestHelper h) {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        var caller = player(h, "BellA" + tag, 10.5, 4.5);
        var ally = player(h, "BellB" + tag, 10.5, 8.5);
        var board = h.getLevel().getScoreboard();
        var team = board.addPlayerTeam("bell_ally" + tag);
        board.addPlayerToTeam(caller.getScoreboardName(), team);
        board.addPlayerToTeam(ally.getScoreboardName(), team);
        var original = enemy(h, 10.5, 10.5);
        call(h, caller, original);
        h.assertFalse(use(ally, original), "Duplicate while summoning");
        h.assertFalse(ally.getCooldowns().isOnCooldown(ally.getOffhandItem().getItem()), "Duplicate on cooldown");
        var side = enemy(h, 14.5, 10.5);
        h.runAtTickTime(11, () -> damage(h, original, 0));
        h.runAtTickTime(13, () -> damage(h, original, 6));
        h.runAtTickTime(25, () -> damage(h, original, 12));
        h.runAtTickTime(37, () -> {
            damage(h, original, 18);
            damage(h, side, 6);
            h.assertFalse(use(ally, original), "Duplicate while marked");
            h.assertFalse(ally.getCooldowns().isOnCooldown(ally.getOffhandItem().getItem()), "Duplicate on cooldown");
            WeaponCombat.hurt(ally, original, 1);
            damage(h, original, 19);
        });
        h.runAtTickTime(49, () -> {
            damage(h, original, 19);
            original.setPos(h.absoluteVec(new Vec3(16.5, 1, 10.5)));
            ally.setPos(original.position().add(0, 0, -2));
            original.setHealth(0.1F);
            ally.attack(original);
            h.assertFalse(original.isAlive(), "Not lethal");
            var far = enemy(h, 10.5, 11.5);
            var blade = enemy(h, 16.5, 14.9);
            h.runAtTickTime(56, () -> damage(h, side, 6));
            h.runAtTickTime(58, () -> {
                damage(h, side, 30);
                damage(h, far, 0);
                damage(h, blade, 0);
            });
            h.runAtTickTime(71, () -> {
                damage(h, side, 30);
                damage(h, blade, 8);
                board.removePlayerTeam(team);
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena")
    public static void starBlades(GameTestHelper h) {
        var p = player(h, "BellStar", 10.5, 8.5);
        var target = enemy(h, 10.5, 10.5);
        call(h, p, target);
        h.runAtTickTime(40, () -> {
            target.setHealth(.1F);
            p.attack(target);
            h.assertFalse(target.isAlive(), "Lethal solo hit failed");
            // At flight tick 8 the opposing blades cross +Z and -Z, 4.4 blocks from the lance.
            var open = enemy(h, 10.5, 14.9);
            var blocked = enemy(h, 10.5, 6.1);
            var direct = enemy(h, 12.5, 10.5);
            var beyond = enemy(h, 10.5, 18.5);
            h.setBlock(9, 1, 8, Blocks.STONE);
            h.runAtTickTime(53, () -> {
                damage(h, direct, 24);
                damage(h, open, 0);
            });
            h.runAtTickTime(62, () -> {
                damage(h, direct, 24);
                damage(h, open, 8);
                damage(h, blocked, 0);
                damage(h, beyond, 0);
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena")
    public static void handBow(GameTestHelper h) {
        shoot(h, false);
    }

    @GameTest(template = "arena")
    public static void handCrossbow(GameTestHelper h) {
        shoot(h, true);
    }

    private static void shoot(GameTestHelper h, boolean crossbow) {
        var p = player(h, crossbow ? "BellCross" : "BellBow", 10.5, 5.5);
        var target = enemy(h, 10.5, 10.5);
        call(h, p, target);
        var bow = new ItemStack(crossbow ? Items.CROSSBOW : Items.BOW);
        p.setItemInHand(MAIN_HAND, bow);
        p.getInventory().add(new ItemStack(Items.ARROW, 4));
        h.runAtTickTime(38, () -> {
            var near = enemy(h, 12.5, 10.5);
            var blade = enemy(h, 10.5, 14.9);
            p.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
            bow.releaseUsing(p.level(), p, bow.getUseDuration(p) - 30);
            if (crossbow) bow.use(p.level(), p, MAIN_HAND);
            h.runAtTickTime(46, () -> {
                h.assertTrue(target.getHealth() < 42, "Arrow missed");
                damage(h, near, 0);
            });
            h.runAtTickTime(63, () -> {
                damage(h, near, 24);
                damage(h, blade, 8);
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena")
    public static void noAutoRing(GameTestHelper h) {
        var p = player(h, "BellWait", 10.5, 8.5);
        var other = player(h, "BellOther", 12.5, 10.5);
        var target = enemy(h, 10.5, 10.5);
        call(h, p, target);
        var near = enemy(h, 12.5, 8.5);
        var outside = enemy(h, 10.5, 14.9);
        h.runAtTickTime(38, () -> target.hurt(p.damageSources().playerAttack(p), 1));
        h.runAtTickTime(50, () -> {
            var auto = new Arrow(p.level(), p, new ItemStack(Items.ARROW), null);
            h.getLevel().addFreshEntity(auto);
            target.hurt(p.damageSources().arrow(auto, p), 1);
            auto.discard();
        });
        h.runAtTickTime(62, () -> other.attack(target));
        h.runAtTickTime(77, () -> p.attack(target));
        h.runAtTickTime(90, () -> {
            damage(h, near, 0);
            damage(h, outside, 6); // only the second rider, no wave
            h.assertTrue(use(other, target), "Expired mark still reserved");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void moveThenMelee(GameTestHelper h) {
        var p = player(h, "BellSolo", 10.5, 5.5);
        var target = enemy(h, 10.5, 10.5);
        call(h, p, target);
        p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
        target.setPos(h.absoluteVec(new Vec3(16.5, 1, 13.5)));
        var replacement = enemy(h, 10.5, 10.5);
        var near = enemy(h, 18.5, 13.5);
        h.runAtTickTime(38, () -> {
            damage(h, target, 0);
            damage(h, replacement, 18);
            p.setPos(replacement.position().add(0, 0, -2));
            p.attack(replacement);
        });
        h.runAtTickTime(50, () -> {
            h.assertTrue(replacement.getHealth() > 39, "Replacement received mark");
            p.setPos(target.position().add(0, 0, -2));
            p.attack(target);
            target.setPos(h.absoluteVec(new Vec3(16.5, 1, 19.5)));
        });
        h.runAtTickTime(59, () -> {
            damage(h, near, 24);
            h.assertTrue(target.getHealth() > 58, "Lance followed the target");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void logoutCancelsStrike(GameTestHelper h) {
        var p = player(h, "BellExit", 10.5, 8.5);
        var target = enemy(h, 10.5, 10.5);
        call(h, p, target);
        h.runAtTickTime(40, () -> {
            damage(h, target, 18);
            var near = enemy(h, 12.5, 10.5);
            p.attack(target);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            h.runAtTickTime(50, () -> {
                damage(h, near, 0);
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena")
    public static void leaveWhileBladesFly(GameTestHelper h) {
        var p = player(h, "BellCancel", 10.5, 8.5);
        var target = enemy(h, 10.5, 10.5);
        call(h, p, target);
        h.runAtTickTime(40, () -> {
            p.attack(target);
            var near = enemy(h, 12.5, 10.5);
            var outer = enemy(h, 10.5, 14.9);
            h.runAtTickTime(51, () -> {
                damage(h, near, 24);
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            });
            h.runAtTickTime(62, () -> {
                damage(h, outer, 0);
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena")
    public static void wallAndSwap(GameTestHelper h) {
        var p = player(h, "BellWall", 10.5, 4.5);
        var target = enemy(h, 10.5, 10.5);
        h.setBlock(10, 1, 7, Blocks.STONE);
        h.setBlock(10, 2, 7, Blocks.STONE);
        h.assertFalse(use(p, target), "Through wall");
        h.assertFalse(p.getCooldowns().isOnCooldown(p.getOffhandItem().getItem()), "Miss cost cooldown");
        h.setBlock(10, 1, 7, Blocks.AIR);
        h.setBlock(10, 2, 7, Blocks.AIR);
        call(h, p, target);
        p.setItemInHand(MAIN_HAND, p.getOffhandItem().copy());
        for (int i = 0; i < 279; i++) p.getCooldowns().tick();
        h.assertTrue(p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "Spare bell bypass");
        p.getCooldowns().tick();
        h.assertFalse(p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "Wrong cooldown duration");
        h.succeed();
    }
}
