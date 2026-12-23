package dev.twf.finalboss.weapon.bell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** One per server level. Keep the shared health key separate from the exact marked entity. */
final class BellSequence {
    static final int COOLDOWN = 280;
    static final int INTERVAL = 12;
    static final int RIDERS = 3;
    static final int OPEN = INTERVAL * RIDERS;
    static final int WINDOW = 40;
    static final int DELAY = 8;
    static final float RIDER_DAMAGE = 6;
    static final float LANCE_DAMAGE = 24;

    final Map<UUID, Call> calls = new HashMap<>();
    final List<Strike> strikes = new ArrayList<>();
    final List<BellStar> waves = new ArrayList<>();

    static final class Call {
        final UUID owner;
        final UUID target;
        final Vec3 origin;
        final long start;
        private int riders;

        Call(UUID owner, UUID target, Vec3 origin, long start) {
            this.owner = owner;
            this.target = target;
            this.origin = origin;
            this.start = start;
        }

        int nextRider(long now) {
            if (riders == RIDERS || now - start < (riders + 1) * INTERVAL) return -1;
            return riders++;
        }

        boolean marked() {
            return riders == RIDERS;
        }

        boolean expired(long now) {
            return now - start >= OPEN + WINDOW;
        }
    }

    record Strike(UUID owner, Vec3 feet, long due) {}

    boolean reserve(UUID key, Call call) {
        Call existing = calls.get(key);
        if (existing != null && !existing.expired(call.start)) return false;
        calls.put(key, call);
        return true;
    }

    // Claim the mark before any effects are emitted. Never look up the victim again after this point.
    boolean ring(UUID key, UUID victim, Vec3 feet, long now) {
        Call call = calls.get(key);
        if (call == null || !call.target.equals(victim) || !call.marked() || call.expired(now)) return false;
        calls.remove(key);
        strikes.add(new Strike(call.owner, feet, now + DELAY));
        return true;
    }

    void forget(UUID owner) {
        calls.values().removeIf(call -> call.owner.equals(owner));
        strikes.removeIf(strike -> strike.owner.equals(owner));
        waves.removeIf(wave -> wave.owner.equals(owner));
    }
}
