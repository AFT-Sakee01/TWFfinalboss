package dev.twf.finalboss.boss.armor.stars;

import dev.twf.finalboss.weapon.shield.BucklerThrows;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="twffinalboss")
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
    public static void tick(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END) return;
        for(ServerPlayer p:event.getServer().getPlayerList().getPlayers()) StarCatch.end(p);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(ShieldBlockEvent event) {
        if(event.getBlockedDamage()>0 && event.getEntity() instanceof ServerPlayer p)
            StarCatch.block(p,event.getDamageSource());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        if(event.getAmount()>0) StarCatch.damage(event.getEntity(),event.getSource());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent event) {
        if(event.getImpactResult()!=ProjectileImpactEvent.ImpactResult.SKIP_ENTITY)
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
