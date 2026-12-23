package dev.twf.finalboss.weapon.lance;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class LanceGameTests {
    // FakePlayer does not tick equipment or recharge. Drive those inputs explicitly,
    // leaving Player.attack, damage, event dispatch, motion and the mark on the real server.
    private static final class Lancer extends FakePlayer {
        final Vec3 center;

        Lancer(GameTestHelper h) {
            super(h.getLevel(), new GameProfile(UUID.randomUUID(), "TollTester"));
            center = h.absoluteVec(new Vec3(12.5, 1, 12.5));
            setPos(center);
            setOnGround(true);
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("twffinalboss:toll_lance"));
            var stack = new ItemStack(item);
            setItemInHand(InteractionHand.MAIN_HAND, stack);
            stack.forEachModifier(EquipmentSlot.MAINHAND,
                    (attribute, modifier) -> getAttribute(attribute).addTransientModifier(modifier));
            h.assertTrue(stack.use(level(), this, InteractionHand.MAIN_HAND).getResult().consumesAction(), "Cast failed");
        }

        void stab(LivingEntity mob, int chargeTicks) {
            setPos(mob.position().add(0, 0, -3.5));
            attackStrengthTicker = chargeTicks;
            setSprinting(true);
            attack(mob);
        }
    }

    private static Creeper foe(GameTestHelper h, double dx, double dz) {
        var mob = h.spawnWithNoFreeWill(EntityType.CREEPER, new Vec3(12.5 + dx, 1, 12.5 + dz));
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        mob.setHealth(80);
        return mob;
    }

    @GameTest(template = "arena")
    public static void lanceReachAndCooldown(GameTestHelper h) {
        var p = new Lancer(h);
        h.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 18, "Panel damage");
        h.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - 1.1) < 1e-5, "Speed");
        h.assertTrue(p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) == 4, "Reach");
        var spare = p.getMainHandItem().copy();
        p.setItemInHand(InteractionHand.OFF_HAND, spare);
        for (int i = 0; i < 159; i++) p.getCooldowns().tick();
        h.assertFalse(spare.use(p.level(), p, InteractionHand.OFF_HAND).getResult().consumesAction(), "Second copy bypassed cooldown");
        p.getCooldowns().tick();
        h.assertFalse(p.getCooldowns().isOnCooldown(spare.getItem()), "Still on cooldown after 160 ticks");
        h.succeed();
    }

    @GameTest(template = "arena")
    public static void lanceThrustWindow(GameTestHelper h) {
        var p = new Lancer(h);
        var early = foe(h, -2, 0);
        var first = foe(h, 0, 0);
        var partial = foe(h, 2, 0);
        var last = foe(h, 0, -2);
        var late = foe(h, 0, 2);
        h.runAfterDelay(29, () -> {
            p.stab(early, 18);
            h.assertTrue(early.getDeltaMovement().lengthSqr() > 0, "Pinned at tick 29");
        });
        h.runAfterDelay(30, () -> {
            p.stab(first, 18);
            h.assertTrue(first.getHealth() == 62 && first.getDeltaMovement().lengthSqr() == 0, "Missed tick 30");
            first.setPos(p.center.add(.45, 0, 0));
        });
        h.runAfterDelay(31, () -> {
            h.assertTrue(first.distanceToSqr(p.center) < 1e-6, "Mob escaped the pin");
            p.stab(partial, 17);
            h.assertTrue(partial.getDeltaMovement().lengthSqr() > 0, "Pinned on partial charge");
        });
        h.runAfterDelay(39, () -> {
            p.stab(last, 18);
            h.assertTrue(last.getHealth() == 62 && last.getDeltaMovement().lengthSqr() == 0, "Missed tick 39");
            h.assertTrue(first.getHealth() == 62, "Landed early");
        });
        h.runAfterDelay(40, () -> {
            p.stab(late, 18);
            h.assertTrue(late.getDeltaMovement().lengthSqr() > 0, "Pinned at tick 40");
        });
        h.runAfterDelay(41, () -> {
            h.assertTrue(first.getHealth() == 30 && last.getHealth() == 46, "Lost normal or impact damage");
            first.knockback(1, 1, 0);
            h.assertTrue(first.getDeltaMovement().lengthSqr() > 0, "Pin outlived impact");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceRingsAndWall(GameTestHelper h) {
        var p = new Lancer(h);
        var inner = foe(h, 1, 0);
        var outer = foe(h, -2.5, 0);
        var outside = foe(h, 0, -2.51);
        var blocked = foe(h, 0, 2);
        h.setBlock(12, 1, 13, Blocks.STONE);
        h.setBlock(12, 2, 13, Blocks.STONE);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        p.setPos(p.center.add(5, 0, 0));
        h.runAfterDelay(39, () -> h.assertTrue(inner.getHealth() == 80, "Early impact"));
        h.runAfterDelay(41, () -> {
            h.assertTrue(inner.getHealth() == 48 && outer.getHealth() == 64, "Wrong boundary damage");
            h.assertTrue(outside.getHealth() == 80 && blocked.getHealth() == 80, "Hit outside ring or through wall");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceBossEscapes(GameTestHelper h) {
        var p = new Lancer(h);
        // removeFreeWill leaves the wither's target selector active in neighbouring arenas.
        var boss = h.spawn(EntityType.WITHER, new Vec3(12.5, 1, 12.5));
        boss.setNoAi(true);
        boss.setNoGravity(true);
        h.runAfterDelay(35, () -> {
            p.stab(boss, 18);
            h.assertTrue(boss.getHealth() < boss.getMaxHealth(), "Thrust missed the boss");
            boss.setDeltaMovement(Vec3.ZERO);
            // Leave both the direct circle and the travelling cardinal blades.
            boss.setPos(p.center.add(4, 0, 4));
        });
        h.runAfterDelay(36, () -> h.assertTrue(boss.getX() > p.center.x + 3, "Boss pinned"));
        h.runAfterDelay(40, () -> h.assertTrue(boss.getX() > p.center.x + 3, "Boss moved back before impact"));
        h.runAfterDelay(54, () -> {
            h.assertTrue(boss.getHealth() >= boss.getMaxHealth() - 18
                    && !WeaponCombat.isSkillDamage(boss.getLastDamageSource()),
                    "Departing boss at " + boss.position() + " has " + boss.getHealth() + " after " + boss.getLastDamageSource());
            h.succeed();
        });
    }

    private static final class Part extends Creeper implements WeaponCombat.EncounterTarget {
        private final UUID hitId;
        boolean allowed = true;

        Part(Lancer p, UUID hitId, double dx, double dz) {
            super(EntityType.CREEPER, p.level());
            this.hitId = hitId;
            setNoAi(true);
            setPos(p.center.add(dx, 0, dz));
            p.level().addFreshEntity(this);
        }

        @Override public boolean allowsDamage(ServerPlayer player) { return allowed; }
        @Override public float adjustSkillDamage(ServerPlayer player, float amount) { return amount / 2; }
        @Override public UUID sharedHitId() { return hitId; }
    }

    @GameTest(template = "arena")
    public static void lanceSharedHealth(GameTestHelper h) {
        var p = new Lancer(h);
        UUID shared = UUID.randomUUID();
        var mount = new Part(p, shared, -2, 0);
        var rider = new Part(p, shared, 0, 0);
        var protectedPart = new Part(p, UUID.randomUUID(), 0, 2);
        h.runAfterDelay(39, () -> protectedPart.allowed = false);
        h.runAfterDelay(41, () -> {
            h.assertTrue(mount.getHealth() == 20 && rider.getHealth() == 4, "Expected one halved inner hit");
            h.assertTrue(protectedPart.getHealth() == 20, "Ignored revoked permission");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceCross(GameTestHelper h) {
        var p = new Lancer(h);
        var center = foe(h, 0, 0);
        var rim = foe(h, 2, 0);
        var along = new Creeper[]{foe(h, 4, 0), foe(h, 0, 4), foe(h, -4, 0), foe(h, 0, -4)};
        var diagonal = foe(h, 3, 3);
        var distant = foe(h, 8.1, 0);
        center.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        rim.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.runAfterDelay(45, () -> {
            for (var mob : along) h.assertTrue(mob.getHealth() == 80, "Wave arrived ahead of the visible head");
        });
        h.runAfterDelay(47, () -> {
            for (var mob : along) h.assertTrue(mob.getHealth() == 72, "Wave missed an axis");
        });
        h.runAfterDelay(54, () -> {
            h.assertTrue(center.getHealth() == 48 && rim.getHealth() == 64, "Wave stacked with impact");
            h.assertTrue(diagonal.getHealth() == 80 && distant.getHealth() == 80, "Hit outside the cross");
            for (var mob : along) h.assertTrue(mob.getHealth() == 72, "Wake dealt damage");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceTerrain(GameTestHelper h) {
        new Lancer(h);
        var near = foe(h, 3.5, 0);
        var wall = foe(h, 5.5, 0);
        var opened = foe(h, -5, 0);
        var closed = foe(h, 0, 5);
        var gap = foe(h, 0, -5);
        h.setBlock(17, 1, 12, Blocks.STONE);
        h.setBlock(9, 1, 12, Blocks.STONE);
        h.setBlock(12, 0, 9, Blocks.AIR);
        h.runAfterDelay(42, () -> {
            h.setBlock(9, 1, 12, Blocks.AIR);
            h.setBlock(12, 1, 15, Blocks.STONE);
        });
        h.runAfterDelay(54, () -> {
            h.assertTrue(near.getHealth() == 72 && wall.getHealth() == 80, "Wrong side of wall");
            h.assertTrue(opened.getHealth() == 72 && closed.getHealth() == 80, "Late terrain change ignored");
            h.assertTrue(gap.getHealth() == 80, "Wave jumped a missing floor block");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceWaveLimit(GameTestHelper h) {
        new Lancer(h);
        var foes = new Creeper[8];
        for (int i = 0; i < foes.length; i++) {
            var dir = LanceWave.direction(i % 4).scale(i < 4 ? 3.5 : 6);
            foes[i] = foe(h, dir.x, dir.z);
            foes[i].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        }
        h.runAfterDelay(54, () -> {
            int hit = 0;
            for (var foe : foes) {
                h.assertTrue(foe.getHealth() == 80 || foe.getHealth() == 72, "Repeated contact");
                if (foe.getHealth() == 72) hit++;
            }
            h.assertTrue(hit == 6, "Expected six total contacts, got " + hit);
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceWavePermission(GameTestHelper h) {
        var p = new Lancer(h);
        UUID shared = UUID.randomUUID();
        var rider = new Part(p, shared, 0, 0);
        var mount = new Part(p, shared, 5, 0);
        var blocked = new Part(p, UUID.randomUUID(), 0, -5);
        var allowed = new Part(p, UUID.randomUUID(), 0, 5);
        var late = foe(h, -7, 0);
        h.runAfterDelay(44, () -> blocked.allowed = false);
        h.runAfterDelay(49, () -> NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p)));
        h.runAfterDelay(54, () -> {
            h.assertTrue(rider.getHealth() == 4 && mount.getHealth() == 20, "Shared hit ID reused");
            h.assertTrue(blocked.getHealth() == 20 && allowed.getHealth() == 16, "Permission or scaling failed");
            h.assertTrue(late.getHealth() == 80, "Wave persisted after logout");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void lanceCleanup(GameTestHelper h) {
        var leaving = new Lancer(h);
        var travelling = new Lancer(h);
        var target = foe(h, 0, 0);
        var other = foe(h, 2, 0);
        h.runAfterDelay(32, () -> {
            leaving.stab(target, 18);
            h.assertTrue(WeaponCombat.hurt(travelling, other, 3), "Skill hit failed");
            other.setDeltaMovement(Vec3.ZERO);
            other.setPos(travelling.center.add(1.5, 0, 0));
        });
        h.runAfterDelay(33, () -> {
            h.assertTrue(Math.abs(other.getX() - travelling.center.x - 1.5) < 1e-6,
                    "Unexpected position after skill hit " + other.position() + " near " + travelling.center);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(leaving));
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(
                    travelling, Level.OVERWORLD, Level.NETHER));
            target.knockback(1, 1, 0);
            h.assertTrue(target.getDeltaMovement().lengthSqr() > 0, "Pin survived logout");
        });
        h.runAfterDelay(41, () -> {
            h.assertTrue(target.getHealth() == 62 && other.getHealth() == 77, "Impact survived cleanup");
            h.succeed();
        });
    }
}
