package dev.twf.finalboss.boss.armor.pieces;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = TwfFinalBoss.ID)
public final class PieceEvents {
    private PieceEvents() {}

    // NeoForge.Pre is BEFORE absorption. Run once at the actual absorption step, after
    // armor, effects and Pre listeners. Keep the original yellow-heart deduction unchanged.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        event.addReductionModifier(DamageContainer.Reduction.ABSORPTION, (container, absorption) -> {
            float health = container.getNewDamage() - absorption;
            float left = PieceDefense.reduce(p, container.getSource(), health);
            if (left != health) container.setNewDamage(absorption + left);
            return absorption;
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void damaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceDefense.afterHealthChange(p);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceState.tick(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceState.fall(p, event.getDistance());
    }

    @SubscribeEvent
    public static void equip(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && PieceState.find(p) != null)
            PieceState.find(p).equipment(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void teleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && PieceState.find(p) != null)
            PieceState.find(p).interrupt();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceState.clear(p);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceState.clear(p);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceState.clear(p);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) PieceState.clear(p);
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        PieceState.stop();
    }
}
