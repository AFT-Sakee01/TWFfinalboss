package dev.twf.finalboss.boss.armor.stars;

import dev.twf.finalboss.weapon.shield.BucklerThrows;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid="twffinalboss")
public final class StarEvents {
    private StarEvents() {}

    @SubscribeEvent public static void start(ServerStartingEvent event) {
        BucklerThrows.onPerfectCatch(StarCatch::perfect);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        BucklerThrows.onPerfectCatch(player->{});
        StarCatch.stop();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) {
        for(ServerPlayer p:event.getServer().getPlayerList().getPlayers()) StarCatch.end(p);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(LivingShieldBlockEvent event) {
        if(event.getBlocked() && event.getBlockedDamage()>0 && event.getEntity() instanceof ServerPlayer p)
            StarCatch.block(p,event.getDamageSource());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent.Post event) {
        if(event.getNewDamage()>0) StarCatch.damage(event.getEntity(),event.getSource());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent event) {
        VanillaShots.impact(event.getProjectile());
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if(event.getEntity() instanceof ServerPlayer observer && event.getTarget() instanceof ServerPlayer owner)
            StarCatch.track(observer,owner);
    }
    @SubscribeEvent public static void equipment(LivingEquipmentChangeEvent event) {
        if(event.getSlot().isArmor() && event.getEntity() instanceof ServerPlayer p) StarCatch.equipment(p);
    }
    @SubscribeEvent public static void unload(EntityLeaveLevelEvent event) {
        if(event.getEntity() instanceof ServerPlayer p) StarCatch.remove(p);
    }
    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if(event.getEntity() instanceof ServerPlayer p) StarCatch.remove(p);
    }
    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if(event.getEntity() instanceof ServerPlayer p) StarCatch.remove(p);
    }
    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent event) {
        if(event.getEntity() instanceof ServerPlayer p) StarCatch.remove(p);
    }
}
