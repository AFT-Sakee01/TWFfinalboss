package dev.twf.finalboss.weapon.staff;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class StaffGameTests {
    private static FakePlayer caster(GameTestHelper h) {
        var p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "StaffTester"));
        p.setPos(h.absoluteVec(new Vec3(5.5, 1, 5.5)));
        p.setOnGround(true);
        var staff = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("twffinalboss", "eclipse_staff"));
        p.setItemInHand(MAIN_HAND, new ItemStack(staff));
        return p;
    }

    private static Creeper enemy(GameTestHelper h, double x, double z) {
        var target = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(x, 1, z));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        target.setHealth(40);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return target;
    }

    private static boolean use(FakePlayer p, InteractionHand hand) {
        return p.getItemInHand(hand).use(p.level(), p, hand).getResult().consumesAction();
    }

    @GameTest(template = "arena")
    public static void staffPreview(GameTestHelper h) {
        var p = caster(h);
        var anchor = h.absoluteVec(new Vec3(12.5, 2.15, 5.5));
        p.setPos(h.absoluteVec(new Vec3(5.5, 1, 12.5)));
        var target = enemy(h, 12.5, 12.5);
        p.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
        var preview = new StaffNetwork.Preview(new StaffRays(p).focus(anchor));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            preview.write(buf);
            h.assertTrue(buf.readableBytes() == 50, "Preview should contain just two points and flags");
            var focus = StaffNetwork.Preview.read(buf).focus();
            h.assertTrue(focus.equals(preview.focus()) && !buf.isReadable(), "Preview lost target precision");
            h.assertTrue(new StaffTrace(p).resolve(focus, MAIN_HAND).aligned(), "Open preview missed convergence");
            h.setBlock(12, 1, 8, Blocks.STONE);
            h.setBlock(12, 2, 8, Blocks.STONE);
            var blocked = new StaffTrace(p).resolve(focus, OFF_HAND);
            h.assertTrue(!blocked.aligned() && blocked.equals(new StaffRays(p).aim(anchor, OFF_HAND)),
                    "Stale preview after a wall and hand swap with the same focus");
            new StaffNetwork.Preview(null).write(buf);
            h.assertTrue(StaffNetwork.Preview.read(buf).focus() == null && !buf.isReadable(), "Preview clear");
            for (var style : StaffNetwork.Style.values()) {
                var beam = style == StaffNetwork.Style.STAR ? blocked.moon() : new StaffBeam(anchor, anchor, false);
                var effect = new StaffNetwork.Effect(1, style, beam);
                effect.write(buf);
                h.assertTrue(buf.readableBytes() == (style == StaffNetwork.Style.STAR ? 51 : 26), "Effect size");
                h.assertTrue(effect.equals(StaffNetwork.Effect.read(buf)) && !buf.isReadable(), "Effect " + style);
            }
        } finally {
            buf.release();
        }
        h.succeed();
    }

    @GameTest(template = "arena")
    public static void staffCrossing(GameTestHelper h) {
        var p = caster(h);
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(12.5, 1, 5.5)));
        h.assertTrue(use(p, MAIN_HAND), "Moon placement failed");
        h.assertFalse(use(p, MAIN_HAND), "Duplicate use in placement tick");
        p.setPos(h.absoluteVec(new Vec3(5.5, 1, 12.5)));
        p.setItemInHand(OFF_HAND, p.getMainHandItem().copy());
        p.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        var center = enemy(h, 12.5, 12.5);
        var gold = enemy(h, 15.5, 12.5);
        var silver = enemy(h, 12.5, 9.5);
        var miss = enemy(h, 15.5, 15.5);
        h.runAfterDelay(2, () -> {
            p.lookAt(Anchor.EYES, center.getBoundingBox().getCenter());
            h.assertTrue(use(p, OFF_HAND), "Moved or swapped hands and lost the moon");
            h.assertTrue(gold.getHealth() == 26 && silver.getHealth() == 26,
                    "Missed a piercing ray " + gold.getHealth() + " " + silver.getHealth());
            h.assertTrue(center.getHealth() == 12 && miss.getHealth() == 40, "Incorrect crossing damage");
            p.setItemInHand(MAIN_HAND, p.getOffhandItem().copy());
            h.assertFalse(use(p, MAIN_HAND), "A second copy reset cooldown");
            StaffServer.spark(p);
            h.assertFalse(center.isAlive(), "Active cooldown suppressed primary attack");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void staffPetalSweep(GameTestHelper h) {
        var p = caster(h);
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(12.5, 1, 5.5)));
        Vec3 moon = new StaffRays(p).placement();
        h.assertTrue(use(p, MAIN_HAND), "Moon placement failed");
        p.setPos(h.absoluteVec(new Vec3(5.5, 1, 12.5)));
        var center = enemy(h, 12.5, 12.5);
        h.runAfterDelay(2, () -> {
            p.lookAt(Anchor.EYES, center.getBoundingBox().getCenter());
            var bloom = EclipseBloom.from(new StaffRays(p).aim(moon, MAIN_HAND));
            h.assertTrue(bloom != null && use(p, MAIN_HAND), "No convergence");
            // Spawn after the direct hit. The two opposite arms would both hit without the wall.
            Vec3 south = h.relativeVec(bloom.sample(1, 8));
            Vec3 north = h.relativeVec(bloom.sample(4, 8));
            var visible = enemy(h, south.x, south.z);
            var hidden = enemy(h, north.x, north.z);
            for (int x = 8; x <= 16; x++) {
                for (int y = 1; y <= 3; y++) h.setBlock(x, y, 11, Blocks.STONE);
            }
            for (int tick = 1; tick <= EclipseBloom.END + 1; tick++) {
                int age = tick;
                h.runAfterDelay(age, () -> {
                    StaffServer.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
                    if (age <= 4) h.assertTrue(visible.getHealth() == 40, "Damage before head arrived");
                    if (age == EclipseBloom.END + 1) {
                        h.assertTrue(center.getHealth() == 12, "Direct hit was counted again");
                        h.assertTrue(visible.getHealth() == 36, "Expected one four-point petal hit");
                        h.assertTrue(hidden.getHealth() == 40, "Petals crossed a new wall");
                        h.succeed();
                    }
                });
            }
        });
    }

    @GameTest(template = "arena")
    public static void staffSeparateSight(GameTestHelper h) {
        var p = caster(h);
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(12.5, 1, 5.5)));
        Vec3 moon = new StaffRays(p).placement();
        h.assertTrue(use(p, MAIN_HAND), "Moon placement failed");
        p.setPos(h.absoluteVec(new Vec3(5.5, 1, 12.5)));
        var center = enemy(h, 12.5, 12.5);
        var before = enemy(h, 12.5, 7);
        var after = enemy(h, 12.5, 10.5);
        h.setBlock(12, 1, 8, Blocks.STONE);
        h.setBlock(12, 2, 8, Blocks.STONE);
        h.runAfterDelay(2, () -> {
            p.lookAt(Anchor.EYES, center.getBoundingBox().getCenter());
            var sight = new StaffRays(p).aim(moon, MAIN_HAND);
            h.assertTrue(EclipseBloom.from(sight) == null, "Blocked moon still started a bloom");
            h.assertTrue(!sight.aligned() && sight.sun().reaches(sight.focus())
                    && !sight.moon().reaches(sight.focus()), "Blocked reticle " + sight);
            h.assertTrue(use(p, MAIN_HAND), "Single clear path should still fire");
            h.assertTrue(center.getHealth() == 26 && before.getHealth() == 26 && after.getHealth() == 40,
                    "Wall affected the wrong beam");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void staffBlockedTip(GameTestHelper h) {
        var p = caster(h);
        p.setPos(h.absoluteVec(new Vec3(5.12, 1, 5.5)));
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(10.5, 1, 11.5)));
        Vec3 moon = new StaffRays(p).placement();
        h.assertTrue(use(p, MAIN_HAND), "Moon placement failed");
        var center = enemy(h, 5.12, 13.5);
        // A corner blocks the right hand but not the eye or the moon.
        h.setBlock(4, 1, 7, Blocks.STONE);
        h.setBlock(4, 2, 7, Blocks.STONE);
        h.runAfterDelay(2, () -> {
            p.lookAt(Anchor.EYES, center.getBoundingBox().getCenter());
            var sight = new StaffRays(p).aim(moon, MAIN_HAND);
            h.assertTrue(EclipseBloom.from(sight) == null, "Blocked sun still started a bloom");
            h.assertTrue(sight.valid() && !sight.sun().reaches(sight.focus())
                    && sight.moon().reaches(sight.focus()), "Sun should stop at corner " + sight);
            h.assertTrue(use(p, MAIN_HAND) && center.getHealth() == 26, "Blocked tip suppressed moon");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void staffGroundFocus(GameTestHelper h) {
        var p = caster(h);
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(12.5, 1, 5.5)));
        Vec3 moon = new StaffRays(p).placement();
        h.assertTrue(use(p, MAIN_HAND), "Moon placement failed");
        var silver = enemy(h, 12.5, 9.5);
        h.runAfterDelay(2, () -> {
            p.setXRot(-75);
            h.assertFalse(use(p, MAIN_HAND), "Sky consumed the pending moon");
        });
        h.runAfterDelay(3, () -> {
            p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(12.5, 1, 12.5)));
            var sight = new StaffRays(p).aim(moon, MAIN_HAND);
            h.assertTrue(sight.aligned(), "Unobstructed floor focus " + sight);
            h.assertTrue(use(p, MAIN_HAND) && silver.getHealth() == 26, "Ground focus did not fire");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void staffSpark(GameTestHelper h) {
        var p = caster(h);
        var near = enemy(h, 5.5, 10.5);
        var far = enemy(h, 5.5, 12.5);
        h.setBlock(5, 1, 8, Blocks.STONE);
        h.setBlock(5, 2, 8, Blocks.STONE);
        p.lookAt(Anchor.EYES, near.getBoundingBox().getCenter());
        p.attack(near);
        h.assertTrue(near.getHealth() == 40, "Staff also dealt vanilla melee damage");
        StaffServer.spark(p);
        h.assertTrue(near.getHealth() == 40, "Star crossed wall");
        h.setBlock(5, 1, 8, Blocks.AIR);
        h.setBlock(5, 2, 8, Blocks.AIR);
        h.runAfterDelay(15, () -> {
            StaffServer.spark(p);
            h.assertTrue(near.getHealth() == 40, "Miss did not consume the 16-tick interval");
        });
        h.runAfterDelay(16, () -> {
            StaffServer.spark(p);
            StaffServer.spark(p);
            h.assertTrue(near.getHealth() == 28 && far.getHealth() == 40, "Star repeated or pierced");
            h.succeed();
        });
    }

    @GameTest(template = "arena", timeoutTicks = 120)
    public static void staffPlacementAndExpiry(GameTestHelper h) {
        var p = caster(h);
        var staff = p.getMainHandItem().getItem();
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(5.5, 1, 18.5)));
        h.assertFalse(use(p, MAIN_HAND), "Placed beyond 12 blocks");
        p.lookAt(Anchor.EYES, h.absoluteVec(new Vec3(5.5, 1, 11.5)));
        h.runAfterDelay(1, () -> {
            h.assertTrue(use(p, MAIN_HAND), "Failed placement consumed cooldown");
            p.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        });
        // FakePlayer does not tick automatically. Drive the expiry boundary while unequipped.
        h.runAfterDelay(80, () -> {
            StaffServer.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
            h.assertFalse(p.getCooldowns().isOnCooldown(staff), "Moon expired early");
        });
        h.runAfterDelay(81, () -> {
            StaffServer.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
            h.assertTrue(p.getCooldowns().isOnCooldown(staff), "Missing timeout cooldown");
            for (int tick = 0; tick < 19; tick++) p.getCooldowns().tick();
            h.assertTrue(p.getCooldowns().isOnCooldown(staff), "Timeout shorter than 20 ticks");
            p.getCooldowns().tick();
            h.assertFalse(p.getCooldowns().isOnCooldown(staff), "Timeout longer than 20 ticks");
            h.succeed();
        });
    }
}
