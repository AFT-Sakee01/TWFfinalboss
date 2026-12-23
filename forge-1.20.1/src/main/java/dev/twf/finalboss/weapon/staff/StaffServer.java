package dev.twf.finalboss.weapon.staff;

import dev.twf.finalboss.combat.WeaponCombat;
import dev.twf.finalboss.weapon.staff.StaffNetwork.Style;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "twffinalboss")
public final class StaffServer {
    private static final Map<ServerPlayer, StaffServer> ACTIVE = new HashMap<>();
    private final EclipseStaffItem item;
    private final StaffState state = new StaffState();
    private StaffTrace.Focus preview;
    private StaffVolley volley;

    private StaffServer(EclipseStaffItem item) {
        this.item = item;
    }

    private static boolean canCast(ServerPlayer player) {
        return player != null && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && !player.hasDisconnected() && !player.isChangingDimension() && !player.isSleeping()
                && !player.isUsingItem() && player.containerMenu == player.inventoryMenu;
    }

    static void spark(ServerPlayer player) {
        if (!canCast(player) || !(player.getMainHandItem().getItem() instanceof EclipseStaffItem item)) return;
        StaffServer session = ACTIVE.computeIfAbsent(player, p -> new StaffServer(item));
        if (!session.state.spark(player.level().getGameTime())) return;
        StaffRays.Pick pick = new StaffRays(player).pick();
        player.swing(InteractionHand.MAIN_HAND, true);
        sound(player, player.getEyePosition(), SoundEvents.AMETHYST_BLOCK_HIT, 0.8f, 1.65f);
        StaffNetwork.effect(player, Style.STAR, new StaffBeam(player.getEyePosition(), pick.point(), pick.blocked()));
        if (pick.enemy() != null) WeaponCombat.hurt(player, pick.enemy(), 12);
    }

    static boolean use(ServerPlayer player, InteractionHand hand, EclipseStaffItem staff) {
        if (!canCast(player) || !player.getItemInHand(hand).is(staff)
                || player.getCooldowns().isOnCooldown(staff)) return false;
        StaffServer session = ACTIVE.computeIfAbsent(player, p -> new StaffServer(staff));
        long now = player.level().getGameTime();
        session.expire(player, now);
        if (!session.state.beginUse(now)) return false;

        StaffRays rays = new StaffRays(player);
        Vec3 moon = session.state.moon();
        if (moon == null) {
            moon = rays.placement();
            if (moon == null) {
                player.displayClientMessage(Component.translatable(staff.getDescriptionId() + ".no_ground"), true);
                return false;
            }
            session.state.place(now, moon);
            sound(player, moon, SoundEvents.AMETHYST_BLOCK_CHIME, 1, 1.3f);
            StaffNetwork.effect(player, Style.ORBIT, moon);
            session.updatePreview(player, rays.focus(moon));
        } else {
            StaffBeam.Sight aim = rays.aim(moon, hand);
            if (!aim.valid()) {
                player.displayClientMessage(Component.translatable(staff.getDescriptionId() + ".no_focus"), true);
                return false;
            }
            session.state.fire(now);
            player.getCooldowns().addCooldown(staff, StaffState.COOLDOWN);
            session.updatePreview(player, null);
            sound(player, aim.sun().from(), SoundEvents.NOTE_BLOCK_BELL.value(), 1, 1.7f);
            sound(player, moon, SoundEvents.NOTE_BLOCK_BELL.value(), 1, 0.75f);
            var launch = new StaffNetwork.Launch(player.getId(), now, aim);
            var dimension = player.level().dimension();
            StaffNetwork.near(dimension, aim.focus(), launch);
            var directHits = rays.strike(aim);
            EclipseBloom bloom = EclipseBloom.from(aim);
            if (bloom != null) {
                session.volley = new StaffVolley(launch, dimension, bloom, directHits);
                sound(player, aim.focus(), SoundEvents.AMETHYST_CLUSTER_BREAK, 0.65f, 1.35f);
            }
        }
        player.swing(hand, true);
        return true;
    }

    private static void sound(ServerPlayer player, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private void updatePreview(ServerPlayer player, StaffTrace.Focus next) {
        if (Objects.equals(preview, next)) return;
        preview = next;
        StaffNetwork.preview(player, next);
    }

    private void expire(ServerPlayer player, long now) {
        Vec3 moon = state.moon();
        if (!state.expire(now)) return;
        player.getCooldowns().addCooldown(item, StaffState.RECOVERY);
        updatePreview(player, null);
        StaffNetwork.effect(player, Style.RECALL, moon);
        sound(player, player.getEyePosition(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.6f, 0.65f);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        StaffServer session = ACTIVE.get(player);
        if (session == null) return;
        long now = player.level().getGameTime();
        if (session.volley != null && !session.volley.advance(player, now)) session.volley = null;
        session.expire(player, now);
        Vec3 moon = session.state.moon();
        if (moon != null) {
            if (player.isSpectator() || !player.isAlive()) {
                session.clear(player, player.level().dimension());
            } else {
                if (now % 10 == 0) StaffNetwork.effect(player, Style.ORBIT, moon);
                session.updatePreview(player, player.isHolding(session.item)
                        ? new StaffRays(player).focus(moon) : null);
            }
        }
        if (session.state.idle(now)) ACTIVE.remove(player);
    }

    private void clear(ServerPlayer player, ResourceKey<Level> dimension) {
        if (volley != null) {
            volley.cancel();
            volley = null;
        }
        Vec3 moon = state.moon();
        if (moon != null) {
            StaffNetwork.near(dimension, moon, new StaffNetwork.Effect(player.getId(), Style.DISMISS,
                    new StaffBeam(moon, moon, false)));
            state.clearMoon();
        }
        if (!player.hasDisconnected()) updatePreview(player, null);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StaffServer session = ACTIVE.get(player);
            if (session != null) session.clear(player, event.getFrom());
        }
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StaffServer session = ACTIVE.remove(player);
            if (session != null) session.clear(player, player.level().dimension());
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StaffServer session = ACTIVE.remove(player);
            if (session != null) session.clear(player, player.level().dimension());
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
