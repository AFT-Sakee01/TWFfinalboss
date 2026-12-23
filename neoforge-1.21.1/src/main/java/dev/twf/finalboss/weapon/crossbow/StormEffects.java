package dev.twf.finalboss.weapon.crossbow;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Authoritative sound cues and a single short burst on a confirmed damage event. */
final class StormEffects {
    private StormEffects() {}

    static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    static void pin(ServerLevel level, Vec3 point, int number) {
        sound(level, point, SoundEvents.CHAIN_PLACE, 1, 0.65f + number * 0.18f);
        sound(level, point, SoundEvents.AMETHYST_BLOCK_HIT, 1, 0.8f + number * 0.18f);
    }

    static void arm(ServerLevel level, StormCage cage) {
        Vec3 at = cage.edges.get(0).from();
        sound(level, at, SoundEvents.CHAIN_HIT, 1, 0.6f);
        sound(level, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.6f, 1.8f);
    }

    static void discharge(ServerLevel level, StormCage cage) {
        Vec3 at = cage.edges.get(0).from();
        sound(level, at, SoundEvents.TRIDENT_THUNDER.value(), 0.65f, 1.6f);
        sound(level, at, SoundEvents.CHAIN_BREAK, 0.9f, 1.25f);
        sound(level, at, SoundEvents.CROSSBOW_SHOOT, 0.9f, 1.55f);
    }

    static void shock(ServerLevel level, LivingEntity target) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY(0.5), target.getZ(),
                8, 0.24, 0.35, 0.24, 0.09);
    }
}
