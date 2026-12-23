package dev.twf.finalboss.boss;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.IdentityHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/** Incoming elemental impact on one cast's ward, before its damage immunity or flight reduction. */
final class WardCharge {
    static final int FIRE=6, BLAST=8;
    private final int goal;
    private float stored;
    private final IdentityHashMap<DamageSource,Float> splash=new IdentityHashMap<>();
    private int frame=-1;

    WardCharge(int goal) { this.goal=goal; }
    boolean ready() { return stored>=goal; }
    String progress() { return (int)stored+"/"+goal; }
    static boolean blast(DamageSource source) {
        return source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.FIREWORKS);
    }
    static boolean direct(ServerPlayer player,DamageSource source) {
        return !WeaponCombat.isSkillDamage(source) && (source.getDirectEntity() instanceof AbstractArrow
                || source.getDirectEntity()==player && source.is(DamageTypes.PLAYER_ATTACK));
    }
    static boolean fire(ServerPlayer player,DamageSource source) {
        if(source.is(DamageTypeTags.IS_FIRE)) return true;
        if(!direct(player,source)) return false;
        if(source.getDirectEntity() instanceof AbstractArrow arrow) return arrow.isOnFire();
        var aspect=player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.FIRE_ASPECT);
        return EnchantmentHelper.getItemEnchantmentLevel(aspect,player.getMainHandItem())>0;
    }
    boolean add(int tick,ServerPlayer player,DamageSource source,float amount) {
        if(ready() || !Float.isFinite(amount) || amount<=0 || source.getEntity()!=player
                || !(goal==BLAST ? blast(source) : fire(player,source))) return false;
        // One detonation can hit both rider and ward. Credit the stronger impact once.
        if(frame!=tick) { splash.clear(); frame=tick; }
        float previous=splash.getOrDefault(source,0f);
        if(amount<=previous) return false;
        splash.put(source,amount);
        stored=Math.min(goal,stored+(amount-previous));
        return true;
    }
}
