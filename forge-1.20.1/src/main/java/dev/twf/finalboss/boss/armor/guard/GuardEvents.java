package dev.twf.finalboss.boss.armor.guard;

import dev.twf.finalboss.combat.WeaponCombat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "twffinalboss")
public final class GuardEvents {
    private GuardEvents() {}

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            StarGuard.tick(level, level.getGameTime());
        }
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer && event.getTarget() instanceof ServerPlayer player) {
            StarGuard.track(observer, player);
        }
    }

    @SubscribeEvent
    public static void equipment(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarGuard.equipment(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarGuard.leave(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarGuard.leave(player);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarGuard.leave(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarGuard.leave(player);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) StarGuard.unload(level);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        StarGuard.stop();
    }

    private record Push(LivingEntity target, Vec3 direction, float before) {}
    private static Push pending;

    static void strike(ServerPlayer owner, LivingEntity target, Vec3 direction) {
        Push previous = pending;
        pending = new Push(target, direction, target.getHealth() + target.getAbsorptionAmount());
        try {
            WeaponCombat.hurt(owner, target, StarSpears.DAMAGE);
        } finally {
            pending = previous;
        }
    }

    // Re-aim the single vanilla impulse at contact, even if the caster has moved.
    // Preserve resistance and cancelled knockback. Do not add a second impulse.
    @SubscribeEvent
    public static void push(LivingKnockBackEvent event) {
        Push hit = pending;
        if (hit == null || event.getEntity() != hit.target) return;
        pending = null;
        if (hit.target.getHealth() + hit.target.getAbsorptionAmount() >= hit.before) {
            event.setStrength(0);
            return;
        }
        event.setStrength(Math.min(.22f, event.getStrength()));
        event.setRatioX(-hit.direction.x);
        event.setRatioZ(-hit.direction.z);
    }
}
