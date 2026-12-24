package dev.twf.finalboss.weapon.shield;

import dev.twf.finalboss.combat.WeaponCombat;
import dev.twf.finalboss.weapon.shield.BucklerNetwork.Action;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = "twffinalboss")
public final class BucklerThrows {
    // The standalone relics build has no encounter or armor classes.
    private static java.util.function.Consumer<ServerPlayer> onPerfect = player -> {};
    public static void onPerfectCatch(java.util.function.Consumer<ServerPlayer> hook) {
        onPerfect = hook;
    }
    private static final Map<UUID, BucklerThrows> ACTIVE = new HashMap<>();
    // Native ItemCooldowns would also suppress normal blocking and the catch input.
    private static final String READY = "twffinalboss:mirror_buckler_ready";
    private final ServerLevel level;
    private final ItemStack original;
    private final BucklerFlight flight;
    private final long launched;
    private final Vec3 origin;
    private int lastHand = -1;
    private MoonFan fan;

    private BucklerThrows(ServerPlayer owner, ItemStack shield) {
        level = owner.serverLevel();
        original = shield;
        launched = level.getGameTime();
        origin = owner.getEyePosition();
        flight = new BucklerFlight(origin, owner.getLookAngle());
    }

    static boolean interact(ServerPlayer owner, ItemStack stack) {
        BucklerThrows active = ACTIVE.get(owner.getUUID());
        if (active != null && active.fan == null) {
            active.flight.press(owner.isShiftKeyDown(), stack == active.original && !stack.isEmpty());
            return true;
        }
        if (!owner.isShiftKeyDown()) return false;
        if (!owner.isAlive() || owner.isSpectator() || owner.isUsingItem()) return true;
        int remaining = cooldown(owner);
        if (remaining > 0) {
            owner.displayClientMessage(Component.translatable(MirrorBucklerItem.KEY + ".cooldown",
                    (remaining + 19) / 20), true);
            return true;
        }

        BucklerThrows cast = new BucklerThrows(owner, stack);
        ACTIVE.put(owner.getUUID(), cast);
        owner.getPersistentData().putLong(READY, cast.launched + BucklerFlight.COOLDOWN);
        cast.sound(cast.origin, SoundEvents.TRIDENT_THROW.value(), 1.15F);
        cast.sync(owner, true);
        return true;
    }

    private static int cooldown(ServerPlayer owner) {
        return (int) Math.max(0L, owner.getPersistentData().getLong(READY) - owner.level().getGameTime());
    }

    private void sync(ServerPlayer owner, boolean launch) {
        int hand = owner.getMainHandItem() == original ? 0 : owner.getOffhandItem() == original ? 1 : -1;
        if (!launch && hand == lastHand && !BucklerFlight.syncAt(flight.remaining())) return;
        lastHand = hand;
        BucklerNetwork.send(owner, flight.position(), flight.motion(owner.getEyePosition()), hand,
                flight.remaining(), cooldown(owner), Action.FLY);
    }

    // The projectile is only a trajectory. Never remove, copy, respawn or give an item.
    // Identity also distinguishes an identical spare after dropping the thrown shield.
    private boolean stillOwned(Inventory inventory) {
        if (original.isEmpty()) return false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot) == original) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer owner)) return;
        BucklerThrows cast = ACTIVE.get(owner.getUUID());
        if (cast == null) return;
        if (cast.level != owner.level() || !owner.isAlive() || owner.isSpectator() || owner.isRemoved()
                || (cast.fan == null && !cast.stillOwned(owner.getInventory()))
                || cast.origin.distanceToSqr(owner.getEyePosition()) > 32 * 32) {
            cancel(owner);
        } else if (cast.fan != null) {
            cast.advanceFan(owner);
        } else if (cast.level.getGameTime() > cast.launched) {
            cast.advance(owner);
        }
    }

    private void advance(ServerPlayer owner) {
        BucklerFlight.Sweep sweep = flight.advance(owner.getEyePosition(), (a, b) -> clip(owner, a, b));
        Vec3 pos = flight.position();
        if (sweep != null) {
            if (sweep.wall()) sound(pos, SoundEvents.SHIELD_BLOCK, 1.35F);
            List<Vec3> hits = new ArrayList<>();
            strike(owner, sweep, hits);
            BucklerNetwork.contacts(owner, false, List.of(), hits);
            if (ACTIVE.get(owner.getUUID()) != this) return;
            if (flight.remaining() == BucklerFlight.AFTER_TURN) sound(pos, SoundEvents.TRIDENT_RETURN, 1.3F);
        }
        if (flight.remaining() == 0) {
            boolean perfect = flight.perfect() && stillOwned(owner.getInventory())
                    && (owner.getMainHandItem() == original || owner.getOffhandItem() == original);
            Vec3 eye = owner.getEyePosition(), look = owner.getLookAngle();
            int arm = owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
            Vec3 muzzle = new MoonFan(eye, look).muzzle(owner.getMainHandItem() == original ? arm : -arm);
            // A shield pressed against glass must never spawn blades on the other side.
            if (clip(owner, eye, muzzle) != null) muzzle = eye;
            if (perfect) {
                owner.getPersistentData().putLong(READY, launched + BucklerFlight.COOLDOWN - BucklerFlight.REFUND);
                fan = new MoonFan(muzzle, look);
                onPerfect.accept(owner);
                sound(muzzle, SoundEvents.CHAIN_HIT, 1.65F);
                sound(muzzle, SoundEvents.PLAYER_ATTACK_SWEEP, 1.46F);
                owner.displayClientMessage(Component.translatable(MirrorBucklerItem.KEY + ".perfect"), true);
            } else {
                ACTIVE.remove(owner.getUUID());
            }
            sound(eye, SoundEvents.ARMOR_EQUIP_IRON.value(), perfect ? 1.6F : 1F);
            BucklerNetwork.send(owner, muzzle, look, -1, 0, cooldown(owner), perfect ? Action.PERFECT : Action.CATCH);
            return;
        }
        if (flight.remaining() == BucklerFlight.WINDOW) sound(pos, SoundEvents.AMETHYST_BLOCK_CHIME, 1.8F);
        sync(owner, false);
    }

    private void advanceFan(ServerPlayer owner) {
        List<Vec3> hits = new ArrayList<>();
        List<MoonFan.Stop> stops = fan.advance((a, b) -> clip(owner, a, b), sweep -> strike(owner, sweep, hits));
        if (ACTIVE.get(owner.getUUID()) != this) return;
        BucklerNetwork.contacts(owner, true, stops, hits);
        if (!hits.isEmpty()) sound(hits.get(0), SoundEvents.AMETHYST_BLOCK_HIT, 1.55F);
        if (fan.finished()) ACTIVE.remove(owner.getUUID());
    }

    private void strike(ServerPlayer owner, BucklerFlight.Sweep sweep, List<Vec3> hits) {
        double radius = fan == null ? BucklerFlight.RADIUS : MoonFan.RADIUS;
        AABB area = new AABB(sweep.start(), sweep.end()).inflate(radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (ACTIVE.get(owner.getUUID()) != this) return;
            if (!WeaponCombat.canHit(owner, target)) continue;
            AABB box = target.getBoundingBox();
            Vec3 contact = sweep.contact(box, radius);
            if (contact == null || clip(owner, contact, BucklerFlight.Sweep.nearest(contact, box)) != null) continue;
            UUID key = WeaponCombat.hitId(target);
            boolean dealt = fan == null
                    ? flight.firstContact(key) && WeaponCombat.hurt(owner, target, sweep.damage())
                    : fan.damage(key, () -> WeaponCombat.hurt(owner, target, MoonFan.DAMAGE));
            if (dealt && hits.size() < MoonFan.LIMIT) {
                hits.add(BucklerFlight.Sweep.nearest(contact, box));
                if (fan == null) sound(contact, SoundEvents.TRIDENT_HIT, sweep.returning() ? 1.45F : 1.1F);
            }
        }
    }

    private Vec3 clip(ServerPlayer owner, Vec3 from, Vec3 to) {
        if (from.equals(to)) return null;
        // Check the entire interval in either direction, including the tiny
        // extension that vanilla's grid traversal applies at both endpoints.
        int x1 = Mth.floor(Math.min(from.x, to.x) - 1e-5) >> 4;
        int z1 = Mth.floor(Math.min(from.z, to.z) - 1e-5) >> 4;
        int x2 = Mth.floor(Math.max(from.x, to.x) + 1e-5) >> 4;
        int z2 = Mth.floor(Math.max(from.z, to.z) + 1e-5) >> 4;
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return from;
            }
        }
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
    }

    private void sound(Vec3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, .8F, pitch);
    }

    @SubscribeEvent
    public static void preventBlock(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof ServerPlayer owner) {
            BucklerThrows cast = ACTIVE.get(owner.getUUID());
            if (cast != null && cast.fan == null && event.getItem().canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
                event.setCanceled(true);
            }
        }
    }

    private static void cancel(ServerPlayer owner) {
        BucklerThrows cast = ACTIVE.remove(owner.getUUID());
        if (cast != null) BucklerNetwork.send(owner, cast.flight.position(), Vec3.ZERO, -1, 0, cooldown(owner), Action.CLEAR);
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) cancel(owner);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) cancel(owner);
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) ACTIVE.remove(owner.getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
