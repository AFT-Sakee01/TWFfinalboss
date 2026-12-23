package dev.twf.finalboss.weapon.staff;

import net.minecraft.world.phys.Vec3;

/** One clock per server player, shared across slots, hands and all copies of the staff. */
final class StaffState {
    static final int SPARK_INTERVAL = 16;
    static final int MOON_LIFE = 80;
    static final int RECOVERY = 20;
    static final int COOLDOWN = 160;

    private long nextSpark;
    private long nextUse;
    private long expires;
    private Vec3 moon;

    boolean spark(long now) {
        if (now < nextSpark) return false;
        nextSpark = now + SPARK_INTERVAL;
        return true;
    }

    boolean beginUse(long now) {
        if (now < nextUse) return false;
        nextUse = now + 1; // At most one placement / aim request per tick.
        return true;
    }

    void place(long now, Vec3 position) {
        moon = position;
        expires = now + MOON_LIFE;
    }

    Vec3 moon() {
        return moon;
    }

    boolean expire(long now) {
        if (moon == null || now < expires) return false;
        moon = null;
        nextUse = expires + RECOVERY;
        return true;
    }

    void fire(long now) {
        moon = null;
        nextUse = now + COOLDOWN;
    }

    void clearMoon() {
        moon = null;
    }

    boolean idle(long now) {
        return moon == null && now >= nextSpark && now >= nextUse;
    }
}
