package dev.twf.finalboss.boss.armor.pieces;

import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.ArmorSignal;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.entity.EquipmentSlot.*;

final class PieceState {
    private static final int COOLDOWN = 160;
    private static final int SLOW_TICKS = 40;
    private static final Map<ServerPlayer, PieceState> ACTIVE = new IdentityHashMap<>();

    final PieceDefense bell = new PieceDefense();
    private final Footwork.Sprint sprint = new Footwork.Sprint();
    private final Footwork.Drop drop = new Footwork.Drop();
    private ItemStack legs = ItemStack.EMPTY, boots = ItemStack.EMPTY;
    private StormEcho echo;
    private long landed = Long.MIN_VALUE;

    static PieceState find(ServerPlayer p) { return ACTIVE.get(p); }
    static PieceState of(ServerPlayer p) { return ACTIVE.computeIfAbsent(p, ignored -> new PieceState()); }

    // Only deadlines follow a player through re-equipping, reconnecting and respawning.
    private static String key(EquipmentSlot slot) {
        return "twffinalboss:ready_" + slot.getName();
    }

    static boolean ready(ServerPlayer p, EquipmentSlot slot, long now) {
        return now >= p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(key(slot));
    }

    static void cooldown(ServerPlayer p, EquipmentSlot slot, long end) {
        CompoundTag data = p.getPersistentData();
        CompoundTag saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putLong(key(slot), end);
        data.put(Player.PERSISTED_NBT_TAG, saved);
    }

    static void tick(ServerPlayer p) {
        boolean trousers = ArmorGear.worn(p, LEGS), shoes = ArmorGear.worn(p, FEET);
        if (!p.isAlive() || p.isRemoved() || p.isSpectator() || p.isChangingDimension()
                || !trousers && !shoes && !ArmorGear.worn(p, CHEST)) {
            clear(p);
            return;
        }
        PieceState state = of(p);
        long now = p.level().getGameTime();
        state.equipment(p);
        if (state.echo != null && !state.echo.tick(now)) state.echo = null;
        state.landed = Long.MIN_VALUE;
        if (!trousers && !shoes) return;
        if (!onFoot(p)) {
            state.sprint.reset();
            state.drop.reset();
            return;
        }
        if (shoes) {
            state.boots = p.getItemBySlot(FEET);
            state.drop.sample(p.position(), now, p.fallDistance <= 0 && supported(p));
        }
        if (trousers) {
            state.legs = p.getItemBySlot(LEGS);
            if (!p.isSprinting() || !ready(p, LEGS, now)) {
                state.sprint.reset();
                return;
            }
            // Accepted player moves update these counters. Teleports do not. A sprint jump
            // is recorded by vanilla as airborne travel, actual flight was excluded above.
            var stats = p.getStats();
            long cm = (long) stats.getValue(Stats.CUSTOM, Stats.SPRINT_ONE_CM)
                    + stats.getValue(Stats.CUSTOM, Stats.FLY_ONE_CM);
            var turn = state.sprint.step(p.position(), now, cm);
            if (turn != null && StormEcho.clearPath(p, turn)) {
                state.echo = new StormEcho(p, turn, now);
                cooldown(p, LEGS, now + COOLDOWN);
            }
        }
    }

    private static boolean onFoot(ServerPlayer p) {
        return !p.getAbilities().flying && !p.isFallFlying() && !p.isPassenger() && !p.isInWaterOrBubble()
                && !p.isInLava() && !p.onClimbable() && !p.isAutoSpinAttack() && !p.hasEffect(MobEffects.LEVITATION);
    }

    private static boolean supported(ServerPlayer p) {
        AABB box = p.getBoundingBox();
        AABB sole = new AABB(box.minX, box.minY - .001, box.minZ, box.maxX, box.minY, box.maxZ);
        return p.level().getBlockCollisions(p, sole).iterator().hasNext();
    }

    static void fall(ServerPlayer p, float distance) {
        PieceState state = find(p);
        if (state == null || state.boots != p.getItemBySlot(FEET) || !ArmorGear.worn(p, FEET)) return;
        long now = p.level().getGameTime();
        Vec3 direction = state.drop.land(p.position(), now, Math.min(distance, p.fallDistance));
        state.drop.reset();
        // Forge 1.20.1 sets the packet's onGround bit *after* doCheckFallDamage.
        if (direction == null || !p.isShiftKeyDown() || !p.isAlive() || p.isSpectator() || !onFoot(p)
                || !ready(p, FEET, now) || !supported(p)) return;
        state.landed = now;
        cooldown(p, FEET, now + COOLDOWN);
        for (var m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(3))) {
            if (m.distanceToSqr(p) <= 9 && StormEcho.ordinary(p, m) && p.hasLineOfSight(m))
                m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS, 1), p);
        }
        ArmorSignal.emit(p, "roots", p.position(), direction, SLOW_TICKS, 0);
    }

    boolean takeLanding(ServerPlayer p) {
        boolean valid = landed == p.level().getGameTime() && p.fallDistance > 0
                && boots == p.getItemBySlot(FEET) && ArmorGear.worn(p, FEET);
        landed = Long.MIN_VALUE;
        return valid;
    }

    void equipment(ServerPlayer p) {
        bell.tick(p, p.level().getGameTime());
        if (legs != ItemStack.EMPTY && (legs != p.getItemBySlot(LEGS) || legs.isEmpty())) {
            sprint.reset();
            releaseEcho();
            legs = ItemStack.EMPTY;
        }
        if (boots != ItemStack.EMPTY && (boots != p.getItemBySlot(FEET) || boots.isEmpty())) {
            drop.reset();
            landed = Long.MIN_VALUE;
            boots = ItemStack.EMPTY;
        }
    }

    void interrupt() {
        sprint.reset();
        drop.reset();
        landed = Long.MIN_VALUE;
        releaseEcho();
    }

    private void releaseEcho() {
        if (echo != null) echo.finish();
        echo = null;
    }

    static void clear(ServerPlayer p) {
        PieceState state = ACTIVE.remove(p);
        if (state != null) {
            state.bell.clear(p, p.level().getGameTime());
            state.interrupt();
        }
    }

    static void stop() {
        ACTIVE.values().forEach(PieceState::interrupt);
        ACTIVE.clear();
    }
}
