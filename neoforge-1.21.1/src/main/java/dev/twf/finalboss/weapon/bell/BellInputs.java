package dev.twf.finalboss.weapon.bell;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.ArrowLooseEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Vanilla sweep damage looks like a normal player attack. Require the original click as well.
 * An arrow's owner alone is insufficient: pair the launch with an actual bow/crossbow release. */
@EventBusSubscriber(modid = "twffinalboss")
public final class BellInputs {
    private static final Map<UUID, UUID> CLICKS = new HashMap<>();
    private static final Map<UUID, Volley> RELEASES = new HashMap<>();
    private static final Map<AbstractArrow, UUID> SHOTS = new WeakHashMap<>();

    private record Volley(boolean crossbow, int remaining) {}

    private BellInputs() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void click(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity target) {
            CLICKS.put(player.getUUID(), target.getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void release(ArrowLooseEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.hasAmmo() || event.getCharge() < 0) return;
        ItemStack bow = event.getBow();
        if (player.getMainHandItem() != bow && player.getOffhandItem() != bow) return;
        if (bow.getItem() instanceof CrossbowItem) {
            int shots = bow.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).getItems().size();
            if (shots > 0) RELEASES.put(player.getUUID(), new Volley(true, Math.min(3, shots)));
        } else if (bow.getItem() instanceof BowItem && BowItem.getPowerForTime(event.getCharge()) >= 0.1F) {
            RELEASES.put(player.getUUID(), new Volley(false, 1));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void spawn(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || RELEASES.isEmpty() || event.loadedFromDisk()
                || !(event.getEntity() instanceof AbstractArrow arrow) || arrow instanceof ThrownTrident
                || !(arrow.getOwner() instanceof ServerPlayer player)) return;
        UUID shooter = player.getUUID();
        Volley volley = RELEASES.get(shooter);
        if (volley == null || volley.crossbow != arrow.shotFromCrossbow()) return;
        SHOTS.put(arrow, shooter);
        if (volley.remaining == 1) RELEASES.remove(shooter);
        else RELEASES.put(shooter, new Volley(true, volley.remaining - 1));
    }

    static boolean manual(ServerPlayer player, LivingEntity victim, DamageSource source) {
        if (player instanceof FakePlayer || WeaponCombat.isSkillDamage(source)) return false;
        if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == player) {
            return CLICKS.remove(player.getUUID(), victim.getUUID());
        }
        return source.is(DamageTypes.ARROW) && source.getDirectEntity() instanceof AbstractArrow arrow
                && arrow.getOwner() == player && player.getUUID().equals(SHOTS.get(arrow));
    }

    @SubscribeEvent
    public static void endTick(ServerTickEvent.Post event) {
        CLICKS.clear();
        RELEASES.clear();
    }

    static void forget(UUID player) {
        CLICKS.remove(player);
        RELEASES.remove(player);
        SHOTS.values().removeIf(player::equals);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        CLICKS.clear();
        RELEASES.clear();
        SHOTS.clear();
    }
}
