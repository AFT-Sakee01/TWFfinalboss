package dev.twf.finalboss.weapon.greatsword;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.Vec3;

/** One server-owned cast, shared across hands and copies of the sword. */
final class HoofRun {
    static final int RECORD_TICKS = 60;
    static final int DELAY_TICKS = 10;
    static final int RETRY_TICKS = 20;
    static final int COOLDOWN_TICKS = 200;

    final HoofRoute route;
    final List<HoofBlade> blades = new ArrayList<>(6);
    private int nextMark;
    private final long started;
    private final Set<UUID> hits = new HashSet<>();
    private long launch = Long.MAX_VALUE;
    private double remaining;

    HoofRun(Vec3 start, long now) {
        route = new HoofRoute(start);
        started = now;
    }

    boolean recording() {
        return launch == Long.MAX_VALUE;
    }

    boolean full(long now) {
        return now - started >= RECORD_TICKS || route.length() >= HoofRoute.LIMIT;
    }

    int seal(long now) {
        remaining = route.length();
        if (route.damage() == 0) return RETRY_TICKS;
        nextMark = HoofRoute.marks(remaining);
        launch = now + DELAY_TICKS;
        return COOLDOWN_TICKS;
    }

    boolean claim(UUID id) {
        return hits.add(id);
    }

    boolean claimed(UUID id) {
        return hits.contains(id);
    }

    int pollMark() {
        return nextMark > 0 && remaining <= nextMark * 4 + 1e-7 ? nextMark-- : 0;
    }

    Vec3 position() {
        return route.at(remaining);
    }

    enum Step { WAITING, LAUNCH, RUNNING, BLOCKED, ARRIVED }

    Step advance(long now, BiPredicate<Vec3, Vec3> visit) {
        if (now < launch) return Step.WAITING;
        double next = Math.max(0, route.length() - (now - launch) * HoofRoute.SPEED);
        if (!route.reverse(remaining, next, visit)) return Step.BLOCKED;
        remaining = next;
        if (now == launch) return Step.LAUNCH;
        return remaining == 0 ? Step.ARRIVED : Step.RUNNING;
    }
}
