package dev.twf.finalboss.boss.armor.guard;

import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.ArmorSignal;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Server thread only. A ward belongs to exactly one cast, independently of the
 * recipient's own wings. Only the cooldown survives a change of player instance. */
public final class StarGuard {
    private static final int DURATION = 60, EARLIEST = 8, COOLDOWN = 500;
    private static final float CAPACITY = 6;
    private static final String READY = "twffinalboss:star_guard_ready";
    private static final Map<ServerPlayer, StarGuard> CASTS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, Ward> WARDS = new IdentityHashMap<>();
    private static int sequence;

    private final ServerPlayer caster;
    private final ServerLevel level;
    private final long opened;
    private final int id;
    private final List<ServerPlayer> holders = new ArrayList<>(4);
    private StarSpears flight;
    private long launched;

    private StarGuard(ServerPlayer caster, long now) {
        this.caster = caster;
        level = caster.serverLevel();
        opened = now;
        sequence = sequence == Integer.MAX_VALUE ? 1 : sequence + 1;
        id = sequence;
    }

    private static boolean present(ServerPlayer player, ServerLevel level) {
        return player.level() == level && player.isAlive() && !player.isRemoved() && !player.isSpectator();
    }

    private boolean valid() {
        return present(caster, level) && ArmorGear.count(caster) == 4;
    }

    private int remaining() {
        return (int) (opened + DURATION - level.getGameTime());
    }

    public static boolean active(ServerPlayer caster) {
        StarGuard cast = CASTS.get(caster);
        return cast != null && cast.flight == null && cast.valid() && cast.remaining() > 0;
    }

    public static void press(ServerPlayer player) {
        press(player, player.serverLevel().players());
    }

    static void press(ServerPlayer player, List<ServerPlayer> players) {
        long now = player.level().getGameTime();
        StarGuard cast = CASTS.get(player);
        if (cast != null) {
            if (!cast.valid()) cast.cancel();
            else if (cast.flight == null && now >= cast.opened + EARLIEST) cast.release(now);
            return;
        }
        if (!present(player, player.serverLevel()) || ArmorGear.count(player) != 4) return;
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        // spend atomically verifies three stars, clears them and syncs. Never spend for a rejected press.
        if (now < saved.getLong(READY) || !StarCatch.spend(player)) return;
        saved.putLong(READY, now + COOLDOWN);
        data.put(Player.PERSISTED_NBT_TAG, saved);

        StarGuard guard = new StarGuard(player, now);
        CASTS.put(player, guard);
        ArmorSignal.emit(player, "open", player.position(), Vec3.ZERO, guard.id, DURATION);
        guard.protect(player);
        if (player.getTeam() == null) return;
        players.stream().filter(ally -> ally != player && present(ally, guard.level)
                        && ally.getTeam() == player.getTeam() && player.distanceToSqr(ally) <= 16
                        && !ally.isInvisibleTo(player) && player.hasLineOfSight(ally))
                .sorted(Comparator.comparingDouble((ServerPlayer ally) -> player.distanceToSqr(ally))
                        .thenComparingInt(ServerPlayer::getId))
                .limit(3).forEach(guard::protect);
    }

    private record Ward(StarGuard cast, float amount) {
        int points() { return Math.round(amount * 100); }

        void update(ServerPlayer player) {
            WARDS.put(player, this);
            ArmorSignal.emit(player, "ward", player.position(), Vec3.ZERO, points(), cast.remaining());
        }
    }

    private void protect(ServerPlayer player) {
        Ward old = WARDS.get(player);
        if (old != null) {
            // Equal amounts with the same deadline keep the original owner. Never stack or revive.
            if (old.cast.valid() && old.amount >= CAPACITY && old.cast.opened >= opened) return;
            old.cast.holders.remove(player);
        }
        holders.add(player);
        new Ward(this, CAPACITY).update(player);
    }

    private static void clearWard(ServerPlayer player, boolean broken) {
        Ward ward = WARDS.remove(player);
        if (ward == null) return;
        ward.cast.holders.remove(player);
        ArmorSignal.emit(player, "break", player.position(), Vec3.ZERO, 0, broken ? 1 : 0);
    }

    /** Called once by the pieces module, after its eligibility, retention and echo checks. */
    public static float absorb(ServerPlayer victim, float amount) {
        Ward ward = WARDS.get(victim);
        if (ward == null || !(amount > 0) || !Float.isFinite(amount)) return amount;
        if (!ward.cast.valid()) {
            ward.cast.cancel();
            return amount;
        }
        if (!present(victim, ward.cast.level) || ward.cast.remaining() <= 0) {
            clearWard(victim, false);
            return amount;
        }
        if (amount >= ward.amount) {
            clearWard(victim, true);
            return amount - ward.amount;
        }
        new Ward(ward.cast, ward.amount - amount).update(victim);
        return 0;
    }

    private void withdraw() {
        for (ServerPlayer holder : List.copyOf(holders)) clearWard(holder, false);
    }

    private void release(long now) {
        withdraw();
        launched = now;
        flight = new StarSpears(caster, id);
    }

    private void cancel() {
        if (!CASTS.remove(caster, this)) return;
        if (flight != null) flight.cancel();
        withdraw();
        ArmorSignal.emit(caster, "cancel", caster.position(), Vec3.ZERO, id, 0);
    }

    static void tick(ServerLevel level, long now) {
        if (CASTS.isEmpty()) return;
        // Damage may synchronously tear down this cast or another player's cast.
        for (StarGuard cast : List.copyOf(CASTS.values())) {
            if (cast.level != level || CASTS.get(cast.caster) != cast) continue;
            if (!cast.valid()) {
                cast.cancel();
            } else if (cast.flight != null) {
                if (now > cast.launched && cast.flight.advance()) CASTS.remove(cast.caster, cast);
            } else if (now >= cast.opened + DURATION) {
                cast.release(now);
            } else {
                for (int i = cast.holders.size() - 1; i >= 0; i--) {
                    ServerPlayer holder = cast.holders.get(i);
                    if (!present(holder, level)) clearWard(holder, false);
                }
            }
        }
    }

    static void track(ServerPlayer observer, ServerPlayer player) {
        StarGuard cast = CASTS.get(player);
        if (active(player)) {
            ArmorSignal.to(observer, player, "open", player.position(), Vec3.ZERO, cast.id, cast.remaining());
        }
        Ward ward = WARDS.get(player);
        if (ward != null && ward.cast.valid() && ward.cast.remaining() > 0) {
            ArmorSignal.to(observer, player, "ward", player.position(), Vec3.ZERO, ward.points(), ward.cast.remaining());
        }
    }

    static void equipment(ServerPlayer player) {
        StarGuard cast = CASTS.get(player);
        if (cast != null && !cast.valid()) cast.cancel();
    }

    static void leave(ServerPlayer player) {
        StarGuard cast = CASTS.get(player);
        if (cast != null) cast.cancel();
        clearWard(player, false);
    }

    static void unload(ServerLevel level) {
        for (StarGuard cast : List.copyOf(CASTS.values())) if (cast.level == level) cast.cancel();
    }

    static void stop() {
        CASTS.clear();
        WARDS.clear();
        sequence = 0;
    }
}
