package dev.twf.finalboss.weapon.crossbow;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class StormCrossbowGameTests {
    // The late-shot target sits at the edge of its structure for more than 100 ticks.
    // Run these in a separate batch from tests firing across adjacent structures.
    private static FakePlayer player(GameTestHelper h, String name, double x, double z) {
        var p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), name));
        p.setPos(h.absoluteVec(new Vec3(x, 1, z)));
        p.setOnGround(true);
        return p;
    }

    private static FakePlayer gunner(GameTestHelper h) {
        var p = player(h, "StormTester", 11.5, 4.5);
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("twffinalboss:storm_crossbow"));
        p.setItemInHand(MAIN_HAND, new ItemStack(item));
        return p;
    }

    private static boolean use(FakePlayer p) {
        return p.getMainHandItem().use(p.level(), p, MAIN_HAND).getResult().consumesAction();
    }

    // FakePlayer has no network connection ticking it. Advance just the desired amount of use time.
    private static void hold(GameTestHelper h, FakePlayer p, int ticks) {
        h.assertTrue(use(p), "Cannot start loading");
        for (int i = 0; i < ticks; i++) p.doTick();
        p.releaseUsingItem();
    }

    private static FakePlayer loaded(GameTestHelper h) {
        var p = gunner(h);
        p.getInventory().add(new ItemStack(Items.ARROW, 3));
        hold(h, p, 24);
        h.assertTrue(StormCrossbowItem.bolts(p.getMainHandItem()) == 3, "Load did not complete");
        h.onEachTick(() -> p.getCooldowns().tick());
        return p;
    }

    private static void fire(GameTestHelper h, FakePlayer p, double x, double y, double z) {
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(x, y, z)));
        int before = StormCrossbowItem.bolts(p.getMainHandItem());
        h.assertTrue(use(p), "Cannot fire at " + h.getTick());
        p.releaseUsingItem();
        h.assertTrue(StormCrossbowItem.bolts(p.getMainHandItem()) == before - 1, "Wrong magazine count");
    }

    private static Creeper enemy(GameTestHelper h, double x, double z) {
        Creeper mob = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(x, 1, z));
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        mob.setHealth(40);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setNoAi(true);
        return mob;
    }

    private static List<Interaction> tails(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(Interaction.class, new AABB(
                h.absoluteVec(new Vec3(2, 0, 2)), h.absoluteVec(new Vec3(20, 6, 20))));
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormAmmo(GameTestHelper h) {
        var p = gunner(h);
        var inv = p.getInventory();
        inv.setItem(1, new ItemStack(Items.SPECTRAL_ARROW, 4));
        inv.setItem(2, new ItemStack(Items.TIPPED_ARROW, 4));
        inv.setItem(3, new ItemStack(Items.ARROW, 2));
        h.assertFalse(use(p), "Special arrows used as regular arrows");
        p.setItemInHand(OFF_HAND, new ItemStack(Items.ARROW));
        hold(h, p, 23);
        h.assertTrue(StormCrossbowItem.bolts(p.getMainHandItem()) == 0
                && inv.countItem(Items.ARROW) == 3, "Early release spent ammo");
        h.assertTrue(use(p), "Cannot reload after interruption");
        p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
        for (int i = 0; i < 24; i++) p.doTick();
        p.releaseUsingItem();
        h.assertTrue(inv.countItem(Items.ARROW) == 2 && StormCrossbowItem.bolts(p.getMainHandItem()) == 0,
                "Partial ammo consumption");
        p.setItemInHand(OFF_HAND, new ItemStack(Items.ARROW));
        hold(h, p, 24);
        h.assertTrue(StormCrossbowItem.bolts(p.getMainHandItem()) == 3
                && inv.countItem(Items.ARROW) == 0 && inv.countItem(Items.SPECTRAL_ARROW) == 4
                && inv.countItem(Items.TIPPED_ARROW) == 4, "Split stacks or special arrows");
        var creative = gunner(h);
        creative.getAbilities().instabuild = true;
        hold(h, creative, 24);
        h.assertTrue(StormCrossbowItem.bolts(creative.getMainHandItem()) == 3, "Creative needs arrows");
        h.succeed();
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormMelee(GameTestHelper h) {
        var p = loaded(h);
        var direct = enemy(h, 7.5, 9.5);
        var inside = enemy(h, 12.5, 11);
        var rim = enemy(h, 9.5, 9.25);
        var outside = enemy(h, 17.5, 11);
        var striker = player(h, "StormAlly", 15.5, 8);
        fire(h, p, 7.5, 1.8, 9.5);
        h.runAtTickTime(6, () -> {
            h.assertTrue(direct.getHealth() == 28, "Direct damage was " + (direct.getMaxHealth() - direct.getHealth()));
            p.setItemInHand(OFF_HAND, p.getMainHandItem().copy());
            h.assertFalse(p.getOffhandItem().use(p.level(), p, OFF_HAND).getResult().consumesAction(),
                    "Second copy ignored interval");
        });
        h.runAtTickTime(13, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(26, () -> fire(h, p, 11.5, 1, 16.5));
        h.runAtTickTime(35, () -> {
            var ends = tails(h);
            h.assertTrue(ends.size() == 3 && inside.getHealth() == 40, "Bad fuse or missing tails " + ends.size());
            var tail = ends.stream().filter(t -> striker.distanceTo(t) < 2).findFirst().orElseThrow();
            h.assertTrue(!tail.shouldBeSaved() && tail.isIgnoringBlockTriggers(), "Physical tail");
            striker.lookAt(Anchor.EYES, tail.getBoundingBox().getCenter());
            striker.attack(tail);
            h.assertTrue(inside.getHealth() == 40 && !tail.isRemoved(), "Non-ally struck pin");
            var board = h.getLevel().getScoreboard();
            var team = board.addPlayerTeam("storm_melee");
            try {
                board.addPlayerToTeam(p.getScoreboardName(), team);
                board.addPlayerToTeam(striker.getScoreboardName(), team);
                striker.attack(tail);
            } finally {
                board.removePlayerTeam(team);
            }
            h.assertTrue(tails(h).isEmpty() && inside.getHealth() == 16 && rim.getHealth() == 24
                    && direct.getHealth() == 12 && outside.getHealth() == 40, "Premature discharge damage");
        });
        h.runAtTickTime(58, () -> {
            h.assertTrue(inside.getHealth() == 16 && rim.getHealth() == 24, "Second pulse");
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormClosingWall(GameTestHelper h) {
        var p = loaded(h);
        var inside = enemy(h, 12.5, 11);
        var cut = enemy(h, 9.5, 9.25);
        var intact = enemy(h, 9.5, 13);
        fire(h, p, 7.5, 1, 9.5);
        h.runAtTickTime(13, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(26, () -> fire(h, p, 11.5, 1, 16.5));
        h.runAtTickTime(35, () -> {
            h.assertTrue(tails(h).size() == 3, "Wall fixture not armed");
            h.setBlock(11, 1, 9, Blocks.STONE);
        });
        h.runAtTickTime(56, () -> {
            h.assertTrue(inside.getHealth() == 40 && cut.getHealth() == 40 && intact.getHealth() == 24,
                    "Wall did not remove the cut edge and interior");
            h.assertTrue(tails(h).isEmpty(), "Tail leaked");
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow", timeoutTicks = 175)
    public static void stormTimeout(GameTestHelper h) {
        var p = loaded(h);
        var rim = enemy(h, 10, 9.25);
        fire(h, p, 7.5, 1, 9.5);
        h.runAtTickTime(13, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(119, () -> h.assertFalse(p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()),
                "Cooldown before timeout"));
        h.runAtTickTime(128, () -> {
            h.assertTrue(p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem())
                    && StormCrossbowItem.bolts(p.getMainHandItem()) == 1 && tails(h).size() == 2,
                    "Timeout failed to keep two pins or the remaining bolt");
            h.assertTrue(rim.getHealth() == 40, "Timeout skipped fuse");
        });
        h.runAtTickTime(148, () -> {
            h.assertTrue(rim.getHealth() == 24 && tails(h).isEmpty(), "Two-pin timeout did not shock");
            for (int i = 0; i < 120; i++) p.getCooldowns().tick();
            p.getInventory().add(new ItemStack(Items.ARROW, 3));
            p.setShiftKeyDown(true);
            hold(h, p, 24);
            h.assertTrue(StormCrossbowItem.bolts(p.getMainHandItem()) == 3
                    && p.getInventory().countItem(Items.ARROW) == 1, "Top-up should cost only missing bolts");
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormAir(GameTestHelper h) {
        var p = loaded(h);
        var flying = enemy(h, 11.5, 16.5);
        flying.setNoGravity(true);
        flying.setPos(flying.position().add(0, 3.25, 0));
        Vec3 floor = h.absoluteVec(new Vec3(14.5, 1, 16.5));
        h.assertTrue(StormBolt.ground(h.getLevel(), p, floor.add(0, 3, 0)) != null
                && StormBolt.ground(h.getLevel(), p, floor.add(0, 3.001, 0)) == null, "Ground search limit");
        var inside = enemy(h, 12.5, 11);
        var rim = enemy(h, 9.5, 9.25);
        fire(h, p, 11.5, 5, 16.5);
        h.runAtTickTime(13, () -> fire(h, p, 7.5, 1, 9.5));
        h.runAtTickTime(26, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(35, () -> h.assertTrue(tails(h).size() == 2 && flying.getHealth() == 28,
                "Unsupported direct must damage without a pin"));
        h.runAtTickTime(55, () -> {
            h.assertTrue(inside.getHealth() == 40 && rim.getHealth() == 24, "Missing pin formed a triangle, inside="+inside.getHealth()+" rim="+rim.getHealth());
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormLine(GameTestHelper h) {
        var p = loaded(h);
        var rim = enemy(h, 9.5, 9.25);
        fire(h, p, 7.5, 1, 9.5);
        h.runAtTickTime(13, () -> fire(h, p, 11.5, 1, 9.5));
        h.runAtTickTime(26, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(35, () -> {
            var ends = tails(h);
            h.assertTrue(ends.size() == 3, "Expected three collinear pins");
            var tail = ends.get(0);
            p.setPos(tail.position().add(0, 0, -1.5));
            p.lookAt(Anchor.EYES, tail.getBoundingBox().getCenter());
            p.attack(tail);
            h.assertTrue(rim.getHealth() == 24 && tails(h).isEmpty(), "Overlapping segments must deal 16 once, rim="+rim.getHealth()+" tails="+tails(h).size());
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow", timeoutTicks = 155)
    public static void stormLateShot(GameTestHelper h) {
        var p = loaded(h);
        var rim = enemy(h, 9.5, 9.25);
        var distant = enemy(h, 21.5, 22.5);
        fire(h, p, 7.5, 1, 9.5);
        h.runAtTickTime(13, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(119, () -> fire(h, p, 21.5, 1.8, 22.5));
        h.runAtTickTime(124, () -> {
            var ends = tails(h);
            h.assertTrue(ends.size() == 2 && distant.getHealth() == 40, "Expected bolt still in flight, ends="+ends.size()+" health="+distant.getHealth());
            var tail = ends.get(0);
            p.setPos(tail.position().add(0, 0, -1.5));
            p.lookAt(Anchor.EYES, tail.getBoundingBox().getCenter());
            p.attack(tail);
            h.assertTrue(rim.getHealth() == 24, "Failed to trigger a timed-out segment");
        });
        h.runAtTickTime(133, () -> {
            h.assertTrue(distant.getHealth() == 28 && tails(h).isEmpty(), "Late direct lost or cage reopened");
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormCrossfire(GameTestHelper h) {
        var p = loaded(h);
        var shocked = enemy(h, 12.5, 11);
        fire(h, p, 7.5, 1, 9.5);
        h.runAtTickTime(13, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(26, () -> fire(h, p, 11.5, 1, 16.5));
        h.runAtTickTime(35, () -> {
            var pin = tails(h).get(0);
            p.setPos(pin.position().add(0, 0, -1.5));
            p.lookAt(Anchor.EYES, pin.getBoundingBox().getCenter());
            p.attack(pin);
            h.assertTrue(shocked.getHealth() == 16, "Missing early pulse");
            // Appears at the intersection of all three gold darts AFTER the instant pulse.
            var late = enemy(h, 11.5, 11.833);
            h.runAtTickTime(37, () -> h.assertTrue(late.getHealth() == 40, "No travel time"));
            h.runAtTickTime(51, () -> {
                h.assertTrue(late.getHealth() == 34 && shocked.getHealth() == 16,
                        "Crossfire did not share its hit set, late=" + late.getHealth() + " pulse=" + shocked.getHealth());
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormCrossfireWall(GameTestHelper h) {
        var p = loaded(h);
        fire(h, p, 7.5, 1, 9.5);
        h.runAtTickTime(13, () -> fire(h, p, 11.5, 1, 9.5));
        h.runAtTickTime(26, () -> fire(h, p, 15.5, 1, 9.5));
        h.runAtTickTime(35, () -> {
            var pin = tails(h).get(0);
            p.setPos(pin.position().add(0, 0, -1.5));
            p.lookAt(Anchor.EYES, pin.getBoundingBox().getCenter());
            p.attack(pin);
            h.assertTrue(tails(h).isEmpty(), "Pin not struck");
            // Block both approaches after launch. The other segment must remain live.
            h.setBlock(8, 1, 9, Blocks.STONE);
            h.setBlock(10, 1, 9, Blocks.STONE);
            var safe = enemy(h, 9.5, 9.5);
            var exposed = enemy(h, 13.5, 9.5);
            h.runAtTickTime(51, () -> {
                h.assertTrue(safe.getHealth() == 40 && exposed.getHealth() == 34,
                        "Late wall or overlapping lines, safe=" + safe.getHealth() + " live=" + exposed.getHealth());
                h.succeed();
            });
        });
    }

    @GameTest(template = "arena", batch = "storm_crossbow")
    public static void stormCleanup(GameTestHelper h) {
        var p = loaded(h);
        var inside = enemy(h, 12.5, 11);
        h.setBlock(9, 1, 7, Blocks.STONE);
        h.setBlock(9, 2, 7, Blocks.STONE);
        var behindWall = enemy(h, 7.5, 9.5);
        fire(h, p, 7.5, 1.7, 9.5);
        h.runAtTickTime(13, () -> {
            h.assertTrue(behindWall.getHealth() == 40, "Bolt passed through wall");
            fire(h, p, 15.5, 1, 9.5);
        });
        h.runAtTickTime(26, () -> fire(h, p, 11.5, 1, 16.5));
        h.runAtTickTime(35, () -> {
            h.assertFalse(tails(h).isEmpty(), "Missing interaction before cleanup");
            StormVolley.dimension(new PlayerEvent.PlayerChangedDimensionEvent(p, Level.OVERWORLD, Level.NETHER));
            h.assertTrue(tails(h).isEmpty(), "Interaction survived dimension change");
        });
        h.runAtTickTime(55, () -> {
            h.assertTrue(inside.getHealth() == 40, "Cancelled cage discharged");
            h.succeed();
        });
    }
}
