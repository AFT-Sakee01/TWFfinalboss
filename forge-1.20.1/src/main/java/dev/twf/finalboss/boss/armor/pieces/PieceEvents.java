package dev.twf.finalboss.boss.armor.pieces;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwfFinalBoss.ID)
public final class PieceEvents {
    private PieceEvents() {}

    // Forge has already charged armor, enchantments and yellow hearts here.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer p)
            event.setAmount(PieceDefense.reduce(p, event.getSource(), event.getAmount()));
    }

    // Player.actuallyHurt emits this synchronously after setHealth, before the next strike.
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void damaged(VanillaGameEvent event) {
        if (event.getVanillaEvent() == GameEvent.ENTITY_DAMAGE && event.getCause() instanceof ServerPlayer p)
            PieceDefense.afterHealthChange(p);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer p) PieceState.tick(p);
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
