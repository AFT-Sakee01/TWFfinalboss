package dev.twf.finalboss.weapon.crossbow;

/** One player's volley, independent of which hand or stack fired a shot. All times are server ticks. */
final class StormTiming {
    static final int CAPACITY = 3;
    static final int LOAD = 24;
    static final int INTERVAL = 12;
    static final int WINDOW = 120;
    static final int FUSE = 20;
    static final int COOLDOWN = 120;

    private int shots;
    private long nextShot;
    private long deadline = Long.MAX_VALUE;
    private boolean grounded;
    private long discharge = Long.MAX_VALUE;

    boolean canShoot(long now) {
        return shots < CAPACITY && now >= nextShot && now < deadline && !armed();
    }

    int shoot(long now) {
        if (!canShoot(now)) throw new IllegalStateException("Volley cannot fire");
        nextShot = now + INTERVAL;
        return ++shots == CAPACITY ? COOLDOWN : INTERVAL;
    }

    // An empty sky shot must not leave an immortal volley. The first actual pin gets its full window.
    void landed(long now, boolean pinned) {
        if (deadline == Long.MAX_VALUE || (!grounded && pinned)) deadline = now + WINDOW;
        grounded |= pinned;
    }

    boolean lastShot() {
        return shots == CAPACITY;
    }

    boolean expired(long now) {
        return !armed() && now >= deadline;
    }

    void arm(long now) {
        discharge = now + FUSE;
    }

    boolean armed() {
        return discharge != Long.MAX_VALUE;
    }

    boolean due(long now) {
        return now >= discharge;
    }
}
