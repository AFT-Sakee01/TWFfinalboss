package dev.twf.finalboss.combat;

import java.lang.reflect.Field;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/** Server-side skill damage only. Each weapon owns its timing, geometry and per-pass hit set. */
public final class WeaponCombat {
    private WeaponCombat() {}

    /** Optional contract for a future encounter. No scene interactions are performed here. */
    public interface EncounterTarget {
        boolean allowsDamage(ServerPlayer player);
        float adjustSkillDamage(ServerPlayer player, float amount);
        UUID sharedHitId();
    }

    public static UUID hitId(LivingEntity target) {
        return target instanceof EncounterTarget part ? part.sharedHitId() : target.getUUID();
    }

    public static boolean canHit(ServerPlayer owner, LivingEntity target) {
        if (owner == null || target == null || owner.level() != target.level()
                || !owner.isAlive() || owner.isSpectator() || owner.isRemoved()
                || !target.isAlive() || target.isRemoved() || target.isSpectator()
                || target.isInvulnerable() || target instanceof Player
                || target instanceof TamableAnimal pet && pet.isTame()
                || target instanceof OwnableEntity owned && owned.getOwnerUUID() != null
                || owner.isAlliedTo(target) || target.isAlliedTo(owner)) {
            return false;
        }
        return target instanceof EncounterTarget part ? part.allowsDamage(owner) : target instanceof Enemy;
    }

    public static boolean isSkillDamage(DamageSource source) {
        return source instanceof SkillSource;
    }

    public static boolean hurt(ServerPlayer owner, LivingEntity target, float amount) {
        if (!canHit(owner, target) || !(amount > 0) || !Float.isFinite(amount)) return false;
        if (target instanceof EncounterTarget part) amount = part.adjustSkillDamage(owner, amount);
        if (!(amount > 0) || !Float.isFinite(amount)) return false;

        // Vanilla compares incoming damage to lastHurt during the protected ticks.
        // Restore BOTH fields even on cancellation, leaving ordinary attacks independent.
        int previousTicks = target.invulnerableTime;
        float before = target.getHealth() + target.getAbsorptionAmount();
        try {
            float previousAmount = Protection.LAST_HURT.getFloat(target);
            try {
                return target.hurt(new SkillSource(owner), amount)
                        && target.getHealth() + target.getAbsorptionAmount() < before;
            } finally {
                target.invulnerableTime = previousTicks;
                Protection.LAST_HURT.setFloat(target, previousAmount);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot restore LivingEntity.lastHurt", e);
        }
    }

    private static final class Protection {
        static final Field LAST_HURT = ObfuscationReflectionHelper.findField(LivingEntity.class, "f_20898_");
    }

    private static final class SkillSource extends DamageSource {
        SkillSource(ServerPlayer owner) {
            super(owner.damageSources().playerAttack(owner).typeHolder(), owner);
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return DamageTypeTags.BYPASSES_COOLDOWN.equals(tag) || super.is(tag);
        }
    }
}
