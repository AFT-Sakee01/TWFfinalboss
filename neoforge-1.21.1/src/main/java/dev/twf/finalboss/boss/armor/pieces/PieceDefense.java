package dev.twf.finalboss.boss.armor.pieces;

import dev.twf.finalboss.boss.ApocalypseKnight;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.ArmorSignal;
import dev.twf.finalboss.boss.armor.guard.StarGuard;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.combat.WeaponCombat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.entity.EquipmentSlot.*;

/** Only damage left for red hearts enters here. Never re-hurt the player or write health/absorption. */
final class PieceDefense {
    static final int WINDOW = 60;
    private static final int COOLDOWN = 300;
    private ItemStack ringing = ItemStack.EMPTY;
    private long until;
    private float before;
    private long hitTick;

    private static boolean hostile(ServerPlayer p, DamageSource source) {
        if (source.is(DamageTypes.GENERIC) || WeaponCombat.isSkillDamage(source)
                || !(source.getEntity() instanceof LivingEntity attacker) || attacker == p
                || attacker instanceof ApocalypseKnight knight && knight.armorPractice()
                || attacker.isSpectator() || attacker.level() != p.level()
                || p.isAlliedTo(attacker) || attacker.isAlliedTo(p)
                || attacker instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return false;
        if (attacker instanceof ServerPlayer other) return other.canHarmPlayer(p);
        return attacker instanceof Enemy || attacker instanceof Mob mob && mob.getTarget() == p;
    }

    static float starReduction(float amount, int stars) {
        return amount * (1 - .04f * Math.max(0, Math.min(3, stars)));
    }

    static float reduce(ServerPlayer p, DamageSource source, float amount) {
        PieceState state = PieceState.find(p);
        if (state != null) state.bell.before = 0;
        if (!(amount > 0) || !Float.isFinite(amount) || !p.isAlive() || p.isSpectator()
                || ArmorGear.exempt(source)) return amount;
        if (source.is(DamageTypeTags.IS_FALL)) {
            return state != null && state.takeLanding(p) ? Math.max(0, amount - 6) : amount;
        }
        if (!hostile(p, source)) return amount;
        if (ArmorGear.count(p) >= 2 && StarCatch.isProjectile(p, source))
            amount = starReduction(amount, StarCatch.count(p));

        boolean chest = ArmorGear.worn(p, CHEST);
        long now = p.level().getGameTime();
        if (chest && state != null && state.bell.armed(p, now)) {
            state.bell.ringing = ItemStack.EMPTY;
            amount = Math.max(0, amount - 4);
            ArmorSignal.emit(p, "toll", p.position(), Vec3.ZERO, 10, 0);
        }
        // A guarded teammate need not wear a single piece.
        if (amount > 0) amount = StarGuard.absorb(p, amount);
        if (chest && amount > 0 && PieceState.ready(p, CHEST, now)) {
            var bell = PieceState.of(p).bell;
            bell.before = p.getHealth();
            bell.hitTick = now;
        }
        return amount;
    }

    static void afterHealthChange(ServerPlayer p) {
        PieceState state = PieceState.find(p);
        if (state == null) return;
        var bell = state.bell;
        float lost = bell.before - p.getHealth();
        bell.before = 0;
        long now = p.level().getGameTime();
        if (bell.hitTick != now || !(lost >= 6) || !p.isAlive() || !ArmorGear.worn(p, CHEST)
                || !PieceState.ready(p, CHEST, now)) return;
        bell.ringing = p.getItemBySlot(CHEST);
        bell.until = now + WINDOW;
        PieceState.cooldown(p, CHEST, now + COOLDOWN);
        ArmorSignal.emit(p, "crack", p.position(), Vec3.ZERO, WINDOW, 0);
    }

    private boolean armed(ServerPlayer p, long now) {
        return now < until && !ringing.isEmpty() && ringing == p.getItemBySlot(CHEST);
    }

    void tick(ServerPlayer p, long now) {
        before = 0;
        if (ringing == ItemStack.EMPTY || armed(p, now)) return;
        clear(p, now);
    }

    void clear(ServerPlayer p, long now) {
        if (ringing != ItemStack.EMPTY && now < until && !p.isRemoved()) ArmorSignal.emit(p, "crack", p.position(), Vec3.ZERO, 0, 0);
        ringing = ItemStack.EMPTY;
    }
}
