package dev.twf.finalboss.weapon.shield;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class MirrorBucklerGameTests {
    private static final String READY = "twffinalboss:mirror_buckler_ready";

    private static ItemStack shield() {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("twffinalboss:mirror_buckler")));
    }

    private static FakePlayer user(GameTestHelper h, InteractionHand hand) {
        FakePlayer p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "MirrorTest"));
        Vec3 at = h.absoluteVec(new Vec3(5.5, 1, 5.5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        p.setOnGround(true);
        p.setItemInHand(hand, shield());
        return p;
    }

    private static void use(FakePlayer p, InteractionHand hand, boolean sneak) {
        p.setShiftKeyDown(sneak);
        p.getItemInHand(hand).use(p.level(), p, hand);
        p.setShiftKeyDown(false);
    }

    private static Creeper foe(GameTestHelper h, double x, double z) {
        Creeper c = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(x, 1, z));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        c.setHealth(40);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return c;
    }

    @GameTest(template = "arena")
    public static void mirrorStrafeSwapAndCatch(GameTestHelper h) {
        FakePlayer p = user(h, MAIN_HAND);
        var front = foe(h, 5.9, 13.5);
        var flank = foe(h, 8.3, 8.5);
        long start = p.level().getGameTime();
        use(p, MAIN_HAND, true);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t > 0 && t <= 16) p.setPos(p.position().add(.25, 0, 0));
            if (t == 8) {
                var original = p.getMainHandItem();
                p.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
                p.setItemInHand(OFF_HAND, original);
            }
            p.doTick();
            if (t == 18) h.assertTrue(front.getHealth() == 28 && flank.getHealth() == 40, "Wrong outward sweep");
            if (t == 29) {
                use(p, OFF_HAND, false);
                h.assertFalse(p.isUsingItem(), "Catch started a block midair");
            }
            if (t == 36) {
                h.assertTrue(front.getHealth() == 10 && flank.getHealth() == 22, "Expected 30 and 18 damage");
                h.assertTrue(p.getPersistentData().getLong(READY) == start + 60, "First valid catch tick missed");
                use(p, OFF_HAND, false);
                h.assertTrue(p.isUsingItem(), "Throw cooldown disabled ordinary guard");
            }
            if (t == 42) {
                h.assertTrue(p.isBlocking(), "Vanilla shield delay did not elapse");
            }
            if (t == 46) h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void mirrorOutboundWallAndEarlyPress(GameTestHelper h) {
        FakePlayer p = user(h, MAIN_HAND);
        var near = foe(h, 5.5, 8.5);
        var behind = foe(h, 5.5, 11.5);
        h.setBlock(5, 2, 10, Blocks.STONE);
        long start = p.level().getGameTime();
        use(p, MAIN_HAND, true);
        h.onEachTick(() -> {
            p.doTick();
            // A wall 4.5 blocks out means turn at 8, window at 21, home at 28.
            int t = (int) h.getTick();
            if (t == 20) {
                use(p, MAIN_HAND, false);
                h.assertFalse(p.isUsingItem(), "Pressed too early but began guarding");
            }
            if (t == 28) {
                h.assertTrue(near.getHealth() == 10 && behind.getHealth() == 40, "Outward wall leaked");
                h.assertTrue(p.getPersistentData().getLong(READY) == start + 120, "Early press refunded");
                use(p, MAIN_HAND, false);
                h.assertTrue(p.isUsingItem(), "Outbound impact did not shorten the route");
            }
            if (t == 38) {
                h.assertTrue(near.getHealth() == 10, "An ordinary catch fired extra blades");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void mirrorNewWallDuringReturn(GameTestHelper h) {
        FakePlayer p = user(h, OFF_HAND);
        var near = foe(h, 5.5, 8.5);
        var far = foe(h, 5.5, 14.5);
        use(p, OFF_HAND, true);
        h.onEachTick(() -> {
            p.doTick();
            if (h.getTick() == 19) h.setBlock(5, 2, 11, Blocks.STONE);
            if (h.getTick() == 26) {
                h.assertTrue(near.getHealth() == 28 && far.getHealth() == 10, "Return wall leaked or lost valid hit");
                use(p, OFF_HAND, false);
                h.assertTrue(p.isUsingItem(), "Return wall did not recall shield immediately");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void mirrorReflectTurns(GameTestHelper h) {
        FakePlayer p = user(h, MAIN_HAND);
        var near = foe(h, 7, 5.5);
        var outer = foe(h, 9, 7.5);
        var distant = foe(h, 13, 5.5);
        var cow = h.spawnWithNoFreeWill(EntityType.COW, new Vec3(9.5, 1, 5.5));
        use(p, MAIN_HAND, true);
        h.onEachTick(() -> {
            p.doTick();
            int t = (int) h.getTick();
            if (t == 30) use(p, MAIN_HAND, false);
            if (t == 34) p.setYRot(-90);
            if (t == 36) h.assertTrue(near.getHealth() == 40, "Reflection hit before flight");
            if (t == 39) {
                h.assertTrue(near.getHealth() == 34, "Overlapping crescents failed to share one hit");
                h.assertTrue(outer.getHealth() == 40, "Instant cone hit a distant target");
            }
            if (t == 46) {
                h.assertTrue(outer.getHealth() == 34, "Curved wing missed after turning at catch");
                h.assertTrue(distant.getHealth() == 40 && cow.getHealth() == cow.getMaxHealth(), "Range/PvE leak");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void mirrorReflectNewGlass(GameTestHelper h) {
        FakePlayer p = user(h, OFF_HAND);
        var before = foe(h, 7, 5.5);
        var behind = foe(h, 10, 5.5);
        use(p, OFF_HAND, true);
        h.onEachTick(() -> {
            p.doTick();
            int t = (int) h.getTick();
            if (t == 34) {
                use(p, OFF_HAND, false);
                p.setYRot(-90);
            }
            if (t == 37) {
                for (int z = 1; z <= 10; z++) h.setBlock(8, 2, z, Blocks.GLASS);
            }
            if (t == 46) {
                h.assertTrue(before.getHealth() == 34 && behind.getHealth() == 40, "Barrage crossed glass");
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena")
    public static void mirrorDropAndReplace(GameTestHelper h) {
        FakePlayer p = user(h, MAIN_HAND);
        var target = foe(h, 5.5, 14.5);
        long start = p.level().getGameTime();
        use(p, MAIN_HAND, true);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            p.doTick();
            if (t == 2) {
                h.assertTrue(p.drop(false), "Could not drop original stack");
                p.setItemInHand(OFF_HAND, shield());
            }
            if (t == 4) use(p, OFF_HAND, true);
            if (t == 39) {
                h.assertTrue(target.getHealth() == 40, "Dropped throw or replacement hit a target");
                h.assertTrue(p.getPersistentData().getLong(READY) == start + 120, "Replacement bypassed cooldown");
                h.assertTrue(p.getMainHandItem().isEmpty() && p.getInventory().countItem(shield().getItem()) == 1,
                        "Replacement stack was duplicated");
                h.assertItemEntityCountIs(shield().getItem(), new net.minecraft.core.BlockPos(5, 1, 5), 12, 1);
                h.succeed();
            }
        });
    }
}
