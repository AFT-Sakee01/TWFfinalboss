package dev.twf.finalboss.weapon.bell;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** One server-owned six-blade volley. The renderer samples this same spiral at fractional ticks. */
final class BellStar {
    static final int ARMS = 6;
    static final int LIFE = 12;
    static final double SPEED = 0.55;
    static final double HEIGHT = 0.52;
    static final double HALF_WIDTH = 0.52;
    static final double HALF_HEIGHT = 0.46;
    static final float DAMAGE = 8;
    static final int STOP = 1, HIT = 2;
    private static final double TURN = Math.PI / (2 * LIFE);
    private static final int SUBSTEPS = 2;

    final UUID owner;
    final Vec3 origin;
    final long start;
    private final Set<UUID> struck;
    private int active = (1 << ARMS) - 1;
    private int age;

    BellStar(UUID owner, Vec3 origin, long start, Set<UUID> directHits) {
        this.owner = owner;
        this.origin = origin;
        this.start = start;
        this.struck = directHits;
    }

    private static double angle(int lane, double t) {
        return Math.PI / 6 + lane * (2 * Math.PI / ARMS) + TURN * t;
    }

    static Vec3 offset(int lane, double t) {
        double a = angle(lane, t);
        double r = SPEED * t;
        return new Vec3(r * Math.cos(a), HEIGHT, r * Math.sin(a));
    }

    static Vec3 tangent(int lane, double t) {
        double a = angle(lane, t), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(c - t * TURN * s, 0, s + t * TURN * c).normalize();
    }

    // Sweep a horizontal disc against the actual footprint. A rounded corner must not turn
    // the narrow gap between two blades into a square hit area.
    static boolean contact(Vec3 a, Vec3 b, AABB box) {
        if (box.maxY < a.y - HALF_HEIGHT || box.minY > a.y + HALF_HEIGHT) return false;
        double r = HALF_WIDTH;
        AABB core = new AABB(box.minX, a.y - 1, box.minZ, box.maxX, a.y + 1, box.maxZ);
        if (core.distanceToSqr(a) <= r * r || core.distanceToSqr(b) <= r * r) return true;
        if (core.inflate(r, 0, 0).clip(a, b).isPresent() || core.inflate(0, 0, r).clip(a, b).isPresent()) return true;
        return corner(a, b, box.minX, box.minZ) || corner(a, b, box.maxX, box.minZ)
                || corner(a, b, box.maxX, box.maxZ) || corner(a, b, box.minX, box.maxZ);
    }

    private static boolean corner(Vec3 a, Vec3 b, double x, double z) {
        double dx = b.x - a.x, dz = b.z - a.z;
        double len2 = dx * dx + dz * dz;
        if (len2 < 1e-12) return false;
        double t = ((x - a.x) * dx + (z - a.z) * dz) / len2;
        if (t < 0 || t > 1) return false;
        double sx = x - a.x - t * dx, sz = z - a.z - t * dz;
        return sx * sx + sz * sz <= HALF_WIDTH * HALF_WIDTH;
    }

    boolean claim(UUID hitId) {
        return struck.add(hitId);
    }

    @FunctionalInterface
    interface Trace {
        int sweep(Vec3 from, Vec3 to);
    }

    // Low six bits identify blocked arms, next six identify successful contacts.
    int step(Trace trace) {
        if (age >= LIFE || active == 0) return 0;
        int events = 0;
        age++;
        for (int lane = 0; lane < ARMS; lane++) {
            int bit = 1 << lane;
            if ((active & bit) == 0) continue;
            Vec3 from = origin.add(offset(lane, age - 1));
            for (int j = 1; j <= SUBSTEPS; j++) {
                Vec3 to = origin.add(offset(lane, age - 1 + (double) j / SUBSTEPS));
                int result = trace.sweep(from, to);
                if ((result & HIT) != 0) events |= bit << ARMS;
                if ((result & STOP) != 0) {
                    active &= ~bit;
                    events |= bit;
                    break;
                }
                from = to;
            }
        }
        return events;
    }

    /** Catch up only missing tick intervals. A blade never reappears behind an obstruction. */
    boolean advance(ServerPlayer caster, long now) {
        while (age < now - start && age < LIFE && active != 0) {
            int events = step((a, b) -> sweep(caster, a, b));
            if (events != 0) BellCue.contact(caster.serverLevel(), this, age, events);
        }
        return age >= LIFE || active == 0;
    }

    private int sweep(ServerPlayer caster, Vec3 a, Vec3 end) {
        HitResult trace = BellArea.clip(caster, a, end);
        if (trace == null) return STOP;
        Vec3 b = trace.getLocation();
        int result = trace.getType() == HitResult.Type.MISS ? 0 : STOP;
        AABB area = new AABB(a, b).inflate(HALF_WIDTH, HALF_HEIGHT, HALF_WIDTH);
        for (LivingEntity mob : caster.serverLevel().getEntitiesOfClass(LivingEntity.class, area)) {
            UUID key = WeaponCombat.hitId(mob);
            AABB box = mob.getBoundingBox();
            if (struck.contains(key) || !contact(a, b, box) || !WeaponCombat.canHit(caster, mob)
                    || !BellArea.clear(caster, a, box.getCenter())) continue;
            if (claim(key) && WeaponCombat.hurt(caster, mob, DAMAGE)) result |= HIT;
        }
        return result;
    }
}
