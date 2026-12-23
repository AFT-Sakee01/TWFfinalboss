package dev.twf.finalboss.weapon.bell;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "twffinalboss")
public final class BellEvents {
    private static final Map<ServerLevel, BellSequence> LEVELS = new HashMap<>();

    private BellEvents() {}

    static boolean call(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        LivingEntity target = BellArea.aim(owner);
        if (target == null) {
            owner.displayClientMessage(Component.translatable(FourRidersBellItem.KEY + ".miss"), true);
            return false;
        }
        BellSequence state = LEVELS.computeIfAbsent(level, unused -> new BellSequence());
        BellSequence.Call call = new BellSequence.Call(owner.getUUID(), target.getUUID(),
                target.position(), level.getGameTime());
        if (!state.reserve(WeaponCombat.hitId(target), call)) {
            owner.displayClientMessage(Component.translatable(FourRidersBellItem.KEY + ".busy"), true);
            return false;
        }
        BellCue.call(level, call);
        return true;
    }

    private static boolean teammate(ServerPlayer owner, ServerPlayer player) {
        return owner == player || owner.isAlliedTo(player);
    }

    private static ServerPlayer online(ServerLevel level, UUID id) {
        return level.getPlayerByUUID(id) instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() ? p : null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        BellSequence state = LEVELS.get(level);
        if (state == null) return;
        long now = level.getGameTime();

        // Damage can synchronously invoke other handlers. Use snapshots and consume due strikes first.
        for (var entry : List.copyOf(state.calls.entrySet())) {
            BellSequence.Call call = entry.getValue();
            ServerPlayer owner = online(level, call.owner);
            if (owner == null || call.expired(now) || (!call.marked() && !BellArea.loaded(level, call.origin))) {
                state.calls.remove(entry.getKey(), call);
                BellCue.stop(level, call.owner, call.origin);
                continue;
            }
            int rider = call.nextRider(now);
            if (rider >= 0) {
                BellCue.hoof(level, call.origin, rider);
                BellArea.hit(owner, call.origin, rider);
            }
            if (!call.marked()) continue;
            if (!(level.getEntity(call.target) instanceof LivingEntity target) || !target.isAlive()) {
                state.calls.remove(entry.getKey(), call);
                BellCue.stop(level, call.owner, call.origin);
            } else if (rider == BellSequence.RIDERS - 1) {
                BellCue.mark(level, call.owner, target);
                for (ServerPlayer ally : level.players()) {
                    if (teammate(owner, ally) && ally.distanceToSqr(target) <= 24 * 24) {
                        ally.displayClientMessage(Component.translatable(FourRidersBellItem.KEY + ".open"), true);
                    }
                }
            }
        }
        for (BellSequence.Strike strike : List.copyOf(state.strikes)) {
            if (now < strike.due() || !state.strikes.remove(strike)) continue;
            ServerPlayer owner = online(level, strike.owner());
            if (owner == null || !BellArea.loaded(level, strike.feet())) {
                BellCue.stop(level, strike.owner(), strike.feet());
                continue;
            }
            // A successful fourth beat owns exactly one impact. Never look up the original entity here.
            var direct = BellArea.hit(owner, strike.feet(), -1);
            var wave = new BellStar(strike.owner(), strike.feet(), now, direct);
            state.waves.add(wave);
            BellCue.land(level, wave);
        }
        for (BellStar wave : List.copyOf(state.waves)) {
            ServerPlayer owner = online(level, wave.owner);
            if (owner == null || !BellArea.loaded(level, wave.origin)) {
                state.waves.remove(wave);
                BellCue.stop(level, wave.owner, wave.origin);
            } else if (wave.advance(owner, now)) {
                state.waves.remove(wave);
            }
        }
        if (state.calls.isEmpty() && state.strikes.isEmpty() && state.waves.isEmpty()) LEVELS.remove(level);
    }

    // Last cancellable damage hook, after armor/absorption but before health is subtracted.
    // Waiting for death would fail the permission check on a lethal finishing blow.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !(event.getAmount() > 0)
                || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        BellSequence state = LEVELS.get(level);
        if (state == null) return;
        UUID key = WeaponCombat.hitId(target);
        BellSequence.Call call = state.calls.get(key);
        if (call == null || !call.marked() || !call.target.equals(target.getUUID())) return;
        ServerPlayer owner = online(level, call.owner);
        if (owner == null || !teammate(owner, player) || !WeaponCombat.canHit(player, target)
                || !BellInputs.manual(player, target, event.getSource())) return;
        if (state.ring(key, target.getUUID(), target.position(), level.getGameTime())) {
            BellCue.lock(level, call.owner, target.position());
        }
    }

    private static void leave(PlayerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID id = player.getUUID();
        BellInputs.forget(id);
        LEVELS.forEach((level, state) -> {
            for (BellSequence.Call call : state.calls.values()) {
                if (call.owner.equals(id)) BellCue.stop(level, id, call.origin);
            }
            for (BellSequence.Strike strike : state.strikes) {
                if (strike.owner().equals(id)) BellCue.stop(level, id, strike.feet());
            }
            for (BellStar wave : state.waves) {
                if (wave.owner.equals(id)) BellCue.stop(level, id, wave.origin);
            }
            state.forget(id);
        });
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        leave(event);
    }

    @SubscribeEvent
    public static void changeLevel(PlayerEvent.PlayerChangedDimensionEvent event) {
        leave(event);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
}
