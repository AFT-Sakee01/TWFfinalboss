package dev.twf.finalboss.weapon.crossbow;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** The pulse owns first claim on each health pool. Feathers can catch late arrivals for 3 each. */
final class StormBarrage {
    static final int DAMAGE = 6;
    static final int LIMIT = 4;
    private final List<StormPattern.Flight> flights;
    private final Set<UUID> claimed;
    private final long released;
    private int stopped;
    private int hits;

    StormBarrage(StormPattern layout, Set<UUID> pulse, long released) {
        flights = layout.flights();
        claimed = new HashSet<>(pulse);
        this.released = released;
    }

    boolean available(UUID id) {
        return hits < LIMIT && !claimed.contains(id);
    }

    boolean claim(UUID id) {
        if (!available(id)) return false;
        claimed.add(id);
        hits++;
        return true;
    }

    /** Returns true when the last dart expires. Stop corrections share a single bit mask per tick. */
    boolean advance(ServerLevel level, ServerPlayer owner, UUID session, long now) {
        int t = (int) (now - released);
        if (t <= 0) return false;
        int changes = 0;
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i < flights.size(); i++) {
            StormPattern.Flight path = flights.get(i);
            int bit = 1 << i;
            if ((stopped & bit) != 0 || t <= path.delay()) continue;
            var hit = StormBolt.sweep(level, owner, path.at(t - 1), path.at(t),
                    target -> available(WeaponCombat.hitId(target)));
            if (t >= path.end()) stopped |= bit;
            if (hit == null) continue;
            stopped |= bit;
            changes |= bit;
            points.add(hit.point());
            var target = hit.victim();
            if (target != null && claim(WeaponCombat.hitId(target)) && WeaponCombat.hurt(owner, target, DAMAGE)) {
                StormEffects.shock(level, target);
            }
        }
        if (changes != 0) {
            // Use the same origin as the emission so observers at the range limit get the stop too.
            StormNetwork.send(level, session, flights.get(0).from().add(0, -StormCage.RAIL, 0),
                    StormNetwork.Event.IMPACTS, changes, points);
        }
        return stopped == (1 << flights.size()) - 1;
    }
}
