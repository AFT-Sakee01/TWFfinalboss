package dev.twf.finalboss.boss.armor.pieces;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.GarrisonMob;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.guard.StarGuard;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static net.minecraft.world.entity.EquipmentSlot.*;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class PieceGameTests {
    private static ServerPlayer wearer(GameTestHelper h, EquipmentSlot... slots) {
        var level = h.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "Armor" + UUID.randomUUID().toString().substring(0, 8));
        var p = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        p.moveTo(h.absoluteVec(new Vec3(10.5, 1, 10.5)));
        p.setOnGround(true);
        level.addNewPlayer(p);
        for (int i = 0; i < 61; i++) p.tick(); // exhaust real spawn protection
        for (var slot : slots) p.setItemSlot(slot, new ItemStack(ArmorGear.item(slot)));
        p.doTick(); // apply the equipped armor attributes
        return p;
    }

    private static void remove(ServerPlayer p) {
        p.serverLevel().removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
    }

    private static class Hit extends DamageSource {
        private final boolean bypassArmor;
        Hit(Mob attacker, boolean bypassArmor) {
            super(attacker.damageSources().mobAttack(attacker).typeHolder(), attacker);
            this.bypassArmor = bypassArmor;
        }
        @Override public boolean scalesWithDifficulty() { return false; }
        @Override public boolean is(TagKey<DamageType> tag) {
            return bypassArmor && tag == DamageTypeTags.BYPASSES_ARMOR || super.is(tag);
        }
    }

    private static final class Field extends Hit implements ArmorGear.Unwardable {
        Field(Mob attacker) { super(attacker, true); }
    }

    private static void hit(GameTestHelper h, ServerPlayer p, DamageSource source, float amount, float loss) {
        p.invulnerableTime = 0;
        p.setHealth(20);
        p.hurt(source, amount);
        h.assertTrue(Math.abs(20 - p.getHealth() - loss) < .001,
                "Expected " + loss + " health loss, got " + (20 - p.getHealth()) + " for " + source);
    }

    @GameTest(template = "arena", batch = "armor_pieces")
    public static void bellWaitsForHealthLoss(GameTestHelper h) {
        var p = wearer(h, CHEST);
        try {
            long now = p.level().getGameTime();
            var mob = EntityType.ZOMBIE.create(h.getLevel());
            var hit = new Hit(mob, true);
            p.hurt(new Hit(mob, false), 7);
            h.assertTrue(p.getArmorValue() == 8 && p.getHealth() > 14 && p.getHealth() < 20
                    && PieceState.ready(p, CHEST, now), "armor was ignored or raw damage armed the bell");
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 0));
            hit(h, p, hit, 9, 5);
            h.assertTrue(p.getAbsorptionAmount() == 0 && PieceState.ready(p, CHEST, now), "absorption triggered crack");
            p.setAbsorptionAmount(4);
            hit(h, p, hit, 10, 6);
            h.assertTrue(!PieceState.ready(p, CHEST, now + 299) && PieceState.ready(p, CHEST, now + 300),
                    "six health points did not arm the bell for a 300 tick cooldown");
            hit(h, p, new Field(mob), 7, 7);
            hit(h, p, p.damageSources().generic(), 5, 5);
            hit(h, p, hit, 5, 1);
            hit(h, p, hit, 5, 5);
            p.setItemSlot(CHEST, ItemStack.EMPTY);
            PieceState.tick(p);
            p.setItemSlot(CHEST, new ItemStack(ArmorGear.item(CHEST)));
            hit(h, p, hit, 7, 7);
            hit(h, p, hit, 4, 4);
            h.assertTrue(!PieceState.ready(p, CHEST, now), "swap reset the cooldown");
            h.assertTrue(ArmorGear.exempt(p.damageSources().genericKill())
                    && ArmorGear.exempt(p.damageSources().fellOutOfWorld()), "judgement or void can be reduced");
        } finally {
            remove(p);
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "armor_pieces", timeoutTicks = 100)
    public static void guardedProjectileOrder(GameTestHelper h) {
        var p = wearer(h, HEAD, CHEST, LEGS, FEET);
        var mob = EntityType.ZOMBIE.create(h.getLevel());
        var strike = new Hit(mob, true);
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (t != 1 && t != 23 && t != 45) return;
            p.setYRot(0);
            p.setXRot(0);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
            p.startUsingItem(InteractionHand.MAIN_HAND);
            for (int i = 0; i < 6; i++) p.doTick();
            mob.setPos(p.position().add(0, 0, 2));
            hit(h, p, strike, 3, 0);
            p.stopUsingItem();
            h.assertTrue(StarCatch.count(p) == 1 + (t - 1) / 22, "missing real shield star at tick " + t);
            if (t != 45) return;
            try {
                p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 0));
                p.invulnerableTime = 0;
                StarCatch.hurt(p, strike, 14);
                h.assertTrue(Math.abs(p.getHealth() - 11.2) < .001 && p.getAbsorptionAmount() == 0
                        && StarCatch.count(p) == 3, "14 - 4 vanilla absorption should leave 8.8 after three stars");
                StarGuard.press(p);
                h.assertTrue(StarGuard.active(p) && StarCatch.count(p) == 0, "guard did not consume three stars");
                hit(h, p, new Field(mob), 8, 8);
                p.setAbsorptionAmount(4);
                hit(h, p, strike, 4, 0);
                hit(h, p, strike, 3, 0); // ring absorbs 3, the extra point expires
                hit(h, p, strike, 10, 4); // untouched personal ward has all six
                hit(h, p, strike, 5, 5);
            } finally {
                remove(p);
            }
            h.succeed();
        });
    }

    @GameTest(template = "arena", batch = "armor_pieces")
    public static void movementBoundaries(GameTestHelper h) {
        var sprint = new Footwork.Sprint();
        for (int i = 0; i <= 20; i++) sprint.step(new Vec3(i * .25, 0, 0), i, i * 25);
        Vec3 pos = new Vec3(5, 0, 0);
        for (int i = 1; i <= 8; i++) {
            double angle = Math.toRadians(i * 7.5);
            pos = pos.add(Math.cos(angle) / 4, 0, Math.sin(angle) / 4);
            var turn = sprint.step(pos, 20 + i, (20 + i) * 25);
            h.assertTrue(i == 8 ? turn != null && turn.corner().x == 5 && turn.direction().x == 1
                    : turn == null, "wrong 60 degree / eight tick boundary " + i);
        }
        for (int i = 0; i <= 19; i++) sprint.step(new Vec3(i * .25, 0, 0), i, i * 25);
        h.assertTrue(sprint.step(new Vec3(4.75, 0, .25), 20, 500) == null, "counted the turn before five blocks");
        h.assertTrue(sprint.step(new Vec3(12, 0, 0), 21, 500) == null, "teleport counted as a turn");
        for (int i = 0; i <= 20; i++) sprint.step(new Vec3(12 + i * .25, 0, 0), i + 22, (i + 22) * 25);
        pos = new Vec3(17, 0, 0);
        for (int i = 1; i <= 9; i++) {
            double a = Math.toRadians(i * 7);
            pos = pos.add(Math.cos(a) / 4, 0, Math.sin(a) / 4);
            h.assertTrue(sprint.step(pos, 42 + i, (42 + i) * 25) == null, "turn history exceeded eight ticks");
        }
        var drop = new Footwork.Drop();
        drop.sample(new Vec3(0, 3, 0), 1, true);
        drop.sample(new Vec3(0, 2, 0), 2, false);
        drop.sample(new Vec3(0, .5, 0), 3, false);
        h.assertTrue(drop.land(Vec3.ZERO, 4, 2.5f) != null, "last contact step should count toward three blocks");
        h.assertTrue(drop.land(new Vec3(0, .01, 0), 4, 2.5f) == null
                && drop.land(Vec3.ZERO, 4, .3f) == null, "short or interrupted fall rewarded");
        drop.reset();
        drop.sample(new Vec3(0, 2, 0), 5, false);
        drop.sample(new Vec3(0, .5, 0), 6, false);
        h.assertTrue(drop.land(Vec3.ZERO, 7, 3) == null, "flight or mid-air equipment change rewarded");
        h.succeed();
    }

    private static Mob defender(GameTestHelper h, String id) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, id));
        var m = (Mob) type.create(h.getLevel());
        m.setNoAi(true);
        m.setPos(h.absoluteVec(new Vec3(10.5, 1, 9.5)));
        h.assertTrue(h.getLevel().addFreshEntity(m), "Could not add " + id);
        return m;
    }

    @GameTest(template = "arena", batch = "armor_pieces")
    public static void echoSelectsMeleeOnly(GameTestHelper h) {
        var p = wearer(h, LEGS);
        var soldier = (GarrisonMob) defender(h, "cracked_halberdier");
        var elite = defender(h, "storm_jailer");
        var knight = defender(h, "apocalypse_knight");
        var first = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(11.5, 1, 10.5));
        var second = h.spawnWithNoFreeWill(EntityType.SPIDER, new Vec3(12.5, 1, 10.5));
        var far = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(14.5, 1, 10.5));
        var archer = h.spawnWithNoFreeWill(EntityType.SKELETON, new Vec3(10.5, 1, 11.5));
        var idle = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(10.5, 1, 12.5));
        try {
            for (Mob m : new Mob[]{soldier, elite, knight, first, second, far, archer}) m.setTarget(p);
            var turn = new Footwork.Heading(10, p.position(), new Vec3(1, 0, 0));
            var echo = new StormEcho(p, turn, 10);
            var target = first.getTarget();
            h.assertTrue(target != null && target != p && target == second.getTarget() && target == soldier.getTarget()
                    && StormEcho.pursue(soldier) && h.getLevel().getEntity(target.getId()) == null,
                    "nearest three should share a real AI target outside the projectile collision world");
            h.assertTrue(archer.getTarget() == p && idle.getTarget() == null && far.getTarget() == p
                    && elite.getTarget() == p && knight.getTarget() == p, "unexpected target changed");
            second.setTarget(idle);
            h.assertTrue(echo.tick(33) && !echo.tick(34) && first.getTarget() == p && soldier.getTarget() == p
                    && second.getTarget() == idle, "expiry stole new aggro or failed to restore pursuit");
            var wall = new BlockPos(11, 1, 10);
            h.setBlock(wall, Blocks.STONE);
            h.assertTrue(!StormEcho.clearPath(p, turn), "image travelled through a wall");
            h.setBlock(wall, Blocks.AIR);
        } finally {
            soldier.discard();
            elite.discard();
            knight.discard();
            remove(p);
        }
        h.succeed();
    }

    private static void descend(GameTestHelper h, ServerPlayer p, boolean glide) {
        Vec3 base = h.absoluteVec(new Vec3(10.5, 1, 10.5));
        var platform = new BlockPos(10, 12, 10);
        h.setBlock(platform, Blocks.STONE);
        p.setPos(base.add(0, 12, 0));
        p.setOnGround(true);
        PieceState.tick(p);
        h.setBlock(platform, Blocks.AIR);
        p.setOnGround(false);
        p.fallDistance = 0;
        for (int i = 1; i <= 11; i++) {
            p.setPos(base.add(0, 12 - i, 0));
            if (glide && i == 4) p.startFallFlying();
            if (glide && i == 6) p.stopFallFlying();
            p.doCheckFallDamage(0, -1, 0, false);
            PieceState.tick(p);
        }
        p.setPos(base);
        p.setShiftKeyDown(true);
        p.invulnerableTime = 0;
        p.doCheckFallDamage(0, -1, 0, true);
    }

    @GameTest(template = "arena", batch = "armor_pieces")
    public static void rootedLanding(GameTestHelper h) {
        var p = wearer(h, FEET);
        var near = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(13.5, 1, 10.5));
        var far = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(13.6, 1, 10.5));
        var elite = defender(h, "shackle_golem");
        // NeoForge places a barrier roof over the arena. Open the vertical test shaft.
        var roof = h.absolutePos(new BlockPos(10, 7, 10));
        var original = h.getLevel().getBlockState(roof);
        try {
            h.getLevel().setBlock(roof, Blocks.AIR.defaultBlockState(), 2);
            long now = p.level().getGameTime();
            descend(h, p, true);
            h.assertTrue(p.getHealth() == 12 && PieceState.ready(p, FEET, now)
                    && !near.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "gliding granted a ring");
            p.setHealth(20);
            descend(h, p, false);
            var slow = near.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            h.assertTrue(p.getHealth() == 18 && slow != null && slow.getDuration() == 40 && slow.getAmplifier() == 1,
                    "real crouching landing should remove six damage and apply Slowness II, hp=" + p.getHealth());
            h.assertTrue(!far.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && !elite.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "roots affected an elite or an out-of-range zombie");
            p.setItemSlot(FEET, new ItemStack(ArmorGear.item(FEET)));
            h.assertTrue(!PieceState.ready(p, FEET, now + 159) && PieceState.ready(p, FEET, now + 160),
                    "changing boots reset the cooldown");
            hit(h, p, p.damageSources().fall(), 7, 7);
        } finally {
            h.getLevel().setBlock(roof, original, 2);
            elite.discard();
            remove(p);
        }
        h.succeed();
    }

    @GameTest(template = "arena", batch = "armor_pieces", timeoutTicks = 100)
    public static void sprintRequiresRealMovement(GameTestHelper h) {
        var p = wearer(h, LEGS);
        var base = h.absoluteVec(new Vec3(3.5, 1, 10.5));
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            p.setOnGround(true);
            p.setSprinting(true);
            Mob chaser = null;
            if (t <= 20) {
                p.setPos(base.add(t * .25, 0, 0));
                p.checkMovementStatistics(.25, 0, 0);
            } else if (t == 21) {
                // The tower can correct a player directly without posting EntityTeleportEvent.
                p.teleportTo(p.getX(), p.getY(), p.getZ() + .5);
            } else if (t <= 41) {
                p.setPos(base.add(5 + (t - 21) * .25, 0, .5));
                p.checkMovementStatistics(.25, 0, 0);
            } else if (t == 42) {
                chaser = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(12.5, 1, 10.5));
                chaser.setTarget(p);
                p.setPos(base.add(10, 0, .75));
                p.checkMovementStatistics(0, 0, .25);
            } else {
                p.setSprinting(false);
            }
            PieceState.tick(p);
            long now = p.level().getGameTime();
            if (t < 42) h.assertTrue(PieceState.ready(p, LEGS, now), "correction was counted as sprinting");
            if (t == 42) {
                h.assertTrue(chaser.getTarget() != p && chaser.getTarget() != null
                        && !PieceState.ready(p, LEGS, now + 159) && PieceState.ready(p, LEGS, now + 160),
                        "registered five block run and turn did not attract a chaser");
                // Inspect this same chaser before any independent AI turn or target change.
                p.setItemSlot(LEGS, new ItemStack(ArmorGear.item(LEGS)));
                PieceState.tick(p);
                h.assertTrue(!PieceState.ready(p, LEGS, now), "changing leggings refreshed cooldown");
                h.assertTrue(chaser.getTarget() == p, "changing leggings failed to restore pursuit, target="
                        + chaser.getTarget() + ", visible=" + chaser.hasLineOfSight(p) + ", alive=" + p.isAlive());
                remove(p);
                h.succeed();
            }
        });
    }

    @GameTest(template = "arena", batch = "armor_pieces", timeoutTicks = 100)
    public static void bellExpiresAndCannotTransfer(GameTestHelper h) {
        var p = wearer(h, CHEST);
        var swap = wearer(h, CHEST);
        var hit = new Hit(EntityType.ZOMBIE.create(h.getLevel()), true);
        h.runAtTickTime(1, () -> {
            hit(h, p, hit, 6, 6);
            hit(h, swap, hit, 6, 6);
            swap.setItemSlot(CHEST, new ItemStack(ArmorGear.item(CHEST)));
            hit(h, swap, hit, 6, 6);
            remove(swap);
        });
        h.runAtTickTime(61, () -> {
            hit(h, p, hit, 6, 6);
            remove(p);
            h.succeed();
        });
    }
}
