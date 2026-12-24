package dev.twf.finalboss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public class RelicTests {
    private static final List<String> IDS = List.of("toll_lance", "hoof_greatsword", "mirror_buckler",
            "storm_crossbow", "eclipse_staff", "four_riders_bell");

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, id)));
    }

    @GameTest(template = "arena")
    public static void sixRelics(GameTestHelper h) {
        var tab = TwfFinalBoss.TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), false,
                h.getLevel().registryAccess()));
        var contents = List.copyOf(tab.getDisplayItems());
        var expected = new ArrayList<>(IDS);
        if (!stack("starbound_helmet").isEmpty())
            expected.addAll(List.of("starbound_helmet", "sundered_bell_chestplate", "stormstride_leggings", "thorncrown_boots"));
        h.assertTrue(contents.size() == expected.size(), "Wrong equipment tab size: " + contents);
        var recipient = player(h, "Collector", 10.5, 10.5);
        var commandSource = recipient.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        for (int i = 0; i < expected.size(); i++) {
            String id = expected.get(i);
            var relic = stack(id);
            h.assertTrue(!relic.isEmpty() && relic.getMaxStackSize() == 1 && contents.get(i).is(relic.getItem()),
                    "Incorrect registry or creative entry for " + id);
            h.getLevel().getServer().getCommands().performPrefixedCommand(commandSource, "give @s twffinalboss:" + id);
            h.assertTrue(recipient.getInventory().countItem(relic.getItem()) == 1, "Failed /give for " + id);
            for (RelicRewards option : RelicRewards.values()) {
                var key = ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, id);
                h.assertTrue(option.selection(key).orElseThrow().is(relic.getItem()), "Wrong reward for " + id);
                h.assertTrue(option.selection(ResourceLocation.withDefaultNamespace("diamond")).isEmpty(),
                        "Non-relic reward allowed");
            }
        }
        h.assertTrue(RelicRewards.FIRST_VICTORY.fragmentCost() == 0 && RelicRewards.REMATCH.fragmentCost() == 2,
                "Wrong fragment costs");
        h.succeed();
    }

    // Emulate the server side of a connected player without a client or socket.
    // Player.doTick normally runs from the network handler. Tests drive it explicitly.
    private static ServerPlayer player(GameTestHelper h, String name, double x, double z) {
        var level = h.getLevel();
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        Vec3 pos = h.absoluteVec(new Vec3(x, 1, z));
        p.moveTo(pos.x, pos.y, pos.z, 0, 0);
        p.setOnGround(true);
        level.addNewPlayer(p);
        return p;
    }

    private static Creeper enemy(GameTestHelper h, double x, double z) {
        Creeper mob = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(x, 1, z));
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setHealth(80);
        return mob;
    }

    private static void damage(GameTestHelper h, Creeper mob, float expected) {
        float actual = mob.getMaxHealth() - mob.getHealth();
        h.assertTrue(Math.abs(actual - expected) < .01, "Expected " + expected + " damage, got " + actual
                + " at " + h.relativeVec(mob.position()) + " tick=" + h.getTick() + " last=" + mob.getLastDamageSource());
    }

    private static boolean use(ServerPlayer player, InteractionHand hand) {
        return player.getItemInHand(hand).use(player.level(), player, hand).getResult().consumesAction();
    }

    @GameTest(template = "arena")
    public static void lancePinAndImpact(GameTestHelper h) {
        var p = player(h, "Lancer", 10.5, 10.5);
        p.setItemInHand(MAIN_HAND, stack("toll_lance"));
        h.assertTrue(use(p, MAIN_HAND), "Cannot place lance mark");
        p.setPos(p.position().add(0, 0, -3.75));
        var center = enemy(h, 10.5, 10.5);
        center.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        var rim = enemy(h, 12.5, 10.5);
        var outside = enemy(h, 13.5, 10.5);
        Vec3 anchor = center.position();
        h.onEachTick(() -> {
            p.doTick();
            if (h.getTick() == 33) {
                h.assertTrue(p.canInteractWithEntity(center, 0), "3.75-block thrust out of range");
                p.attack(center);
                damage(h, center, 18);
                center.setDeltaMovement(.5, 0, 0);
            }
            if (h.getTick() == 38) {
                h.assertTrue(center.position().distanceTo(anchor) < .01, "Pin did not hold");
                damage(h, rim, 0);
            }
            if (h.getTick() == 42) {
                damage(h, center, 50);
                damage(h, rim, 16);
                damage(h, outside, 0);
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void swordCorner(GameTestHelper h) {
        var p = player(h, "Rider", 5.5, 5.5);
        p.setItemInHand(MAIN_HAND, stack("hoof_greatsword"));
        h.assertTrue(use(p, MAIN_HAND), "Cannot start sword route");
        var first = enemy(h, 7.5, 6.25);
        var second = enemy(h, 10.25, 7.5);
        var third = enemy(h, 11.5, 10.25);
        var outside = enemy(h, 7.5, 9.5);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            // Supply the same downward velocity a walking client normally has after its first tick.
            // Discard incidental pushes from the test mobs so the route is exactly 4 + 4 + 4.
            p.setDeltaMovement(0, -.0784, 0);
            double x = 5.5 + .25 * (Math.min(t, 16) + Math.max(0, Math.min(16, t - 32)));
            double z = 5.5 + .25 * Math.max(0, Math.min(16, t - 16));
            p.setPos(h.absoluteVec(new Vec3(x, 1, z)));
            p.setOnGround(true);
            p.doTick();
            if (t == 49) {
                use(p, MAIN_HAND);
                h.assertTrue(p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "Route not sealed");
            }
            if (t == 55) damage(h, third, 0);
            if (t == 67) {
                damage(h, third, 28);
                damage(h, first, 0);
            }
            if (t == 86) {
                damage(h, first, 28);
                damage(h, second, 28);
                damage(h, third, 28);
                damage(h, outside, 0);
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void strafeAndCatch(GameTestHelper h) {
        var p = player(h, "Defender", 5.5, 5.5);
        p.setItemInHand(OFF_HAND, stack("mirror_buckler"));
        p.setShiftKeyDown(true);
        long start = p.level().getGameTime();
        h.assertTrue(use(p, OFF_HAND), "Cannot throw shield");
        p.setShiftKeyDown(false);
        var outgoing = enemy(h, 5.5, 10.5);
        var both = enemy(h, 5.5, 15);
        var returning = enemy(h, 7.5, 10.5);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 16) p.setPos(p.position().add(.25, 0, 0));
            p.doTick();
            if (t == 18) {
                damage(h, outgoing, 12);
                damage(h, both, 12);
                damage(h, returning, 0);
            }
            if (t == 31) {
                use(p, OFF_HAND);
                h.assertFalse(p.isUsingItem(), "Blocked while in flight");
            }
            if (t == 39) {
                damage(h, outgoing, 12);
                damage(h, both, 30);
                damage(h, returning, 18);
                h.assertTrue(p.getPersistentData().getLong("twffinalboss:mirror_buckler_ready") == start + 60,
                        "Perfect catch did not refund 3 seconds");
                use(p, OFF_HAND);
                h.assertTrue(p.isUsingItem(), "Cannot block after return");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void threePins(GameTestHelper h) {
        var p = player(h, "Gunner", 11.5, 4.5);
        var bow = stack("storm_crossbow");
        p.setItemInHand(MAIN_HAND, bow);
        p.getInventory().add(new ItemStack(Items.ARROW, 3));
        var direct = enemy(h, 7.5, 9.5);
        var inside = enemy(h, 13, 11);
        var edge = enemy(h, 9.5, 9.25);
        var outside = enemy(h, 17, 14);
        h.assertTrue(use(p, MAIN_HAND), "Load rejected");
        h.onEachTick(() -> {
            p.doTick();
            int t = (int) h.getTick();
            if (t == 26) {
                p.releaseUsingItem();
                h.assertTrue(p.getInventory().countItem(Items.ARROW) == 0, "Expected three arrows consumed");
                p.lookAt(Anchor.EYES, direct.getBoundingBox().getCenter());
                h.assertTrue(use(p, MAIN_HAND), "First shot rejected");
                p.releaseUsingItem();
            }
            if (t == 33) {
                damage(h, direct, 12);
                h.assertFalse(use(p, MAIN_HAND), "Shot interval bypassed");
            }
            if (t == 39 || t == 52) {
                Vec3 point = t == 39 ? new Vec3(15.5, 1, 9.5) : new Vec3(11.5, 1, 16.5);
                p.lookAt(Anchor.EYES, h.absoluteVec(point));
                h.assertTrue(use(p, MAIN_HAND), "Shot rejected at tick " + t);
                p.releaseUsingItem();
            }
            if (t == 62) {
                var pins = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Interaction.class,
                        p.getBoundingBox().inflate(18)).stream().map(e -> h.relativeVec(e.position())).toList();
                h.assertTrue(pins.size() == 3, "Expected three pins, found " + pins);
                damage(h, inside, 0);
            }
            if (t == 80) {
                damage(h, inside, 24);
                damage(h, edge, 16);
                damage(h, outside, 0);
                h.assertTrue(p.getCooldowns().isOnCooldown(bow.getItem()), "Missing third shot cooldown");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void twoRays(GameTestHelper h) {
        var p = player(h, "Astronomer", 11.5, 4.5);
        var staff = stack("eclipse_staff");
        p.setItemInHand(MAIN_HAND, staff);
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(5.5, 1, 10.5)));
        h.assertTrue(use(p, MAIN_HAND), "Cannot place moon");
        var focus = enemy(h, 11.5, 10.5);
        var sun = enemy(h, 11.5, 13);
        var moon = enemy(h, 8.5, 10.5);
        var outside = enemy(h, 8.5, 13);
        h.runAtTickTime(5, () -> {
            p.lookAt(Anchor.EYES, focus.getBoundingBox().getCenter());
            h.assertTrue(use(p, MAIN_HAND), "Cannot fire rays");
            damage(h, focus, 28);
            damage(h, sun, 14);
            damage(h, moon, 14);
            damage(h, outside, 0);
            h.assertTrue(p.getCooldowns().isOnCooldown(staff.getItem()), "Missing staff cooldown");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void bellAllyFinisher(GameTestHelper h) {
        var owner = player(h, "Caller", 10.5, 4.5);
        var ally = player(h, "Finisher", 10.5, 8.5);
        var board = h.getLevel().getScoreboard();
        var team = board.addPlayerTeam("twf_bell_test");
        board.addPlayerToTeam(owner.getScoreboardName(), team);
        board.addPlayerToTeam(ally.getScoreboardName(), team);
        owner.setItemInHand(OFF_HAND, stack("four_riders_bell"));
        ally.setItemInHand(OFF_HAND, stack("four_riders_bell"));
        var target = enemy(h, 10.5, 10.5);
        owner.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
        ally.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
        h.assertTrue(use(owner, OFF_HAND), "Bell call rejected");
        h.assertFalse(use(ally, OFF_HAND), "Duplicate reservation allowed");
        h.assertFalse(ally.getCooldowns().isOnCooldown(ally.getOffhandItem().getItem()), "Failed call cost cooldown");
        h.runAtTickTime(38, () -> {
            damage(h, target, 18);
            WeaponCombat.hurt(ally, target, 1);
            damage(h, target, 19);
        });
        h.runAtTickTime(49, () -> {
            damage(h, target, 19);
            target.setHealth(.1f);
            ally.attack(target);
            h.assertFalse(target.isAlive(), "Finisher failed to kill");
            var near = enemy(h, 12.5, 10.5);
            var far = enemy(h, 14.5, 10.5);
            h.runAtTickTime(54, () -> damage(h, near, 0));
            h.runAtTickTime(59, () -> {
                damage(h, near, 24);
                damage(h, far, 0);
                board.removePlayerTeam(team);
                h.succeed();
            });
        });
    }
}
