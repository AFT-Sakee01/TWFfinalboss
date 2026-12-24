package dev.twf.finalboss.boss.armor.guard;

import dev.twf.finalboss.boss.armor.ArmorSignal;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One server flight, with the same fixed origin and yaw basis as the client's salvo. */
public final class StarSpears {
    static final int COUNT = 12, LIFE = 10, LIMIT = 6;
    static final double STEP = 8.0 / LIFE, RADIUS = .25;
    static final float DAMAGE = 8;
    private static final double MISS = Double.POSITIVE_INFINITY, EPS = 1e-9;
    private final ServerPlayer owner;
    private final int id;
    private final Vec3 origin;
    private final Vec3[] directions = new Vec3[COUNT];
    private final Set<UUID> struck = new HashSet<>();
    private int stopped;
    private int age;
    private boolean canceled;

    StarSpears(ServerPlayer owner, int id) {
        this.owner = owner;
        this.id = id;
        origin = owner.getBoundingBox().getCenter();
        double yaw = Math.toRadians(owner.getYRot());
        Vec3 first = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        for (int i = 0; i < COUNT; i++) directions[i] = direction(first, i);
        ArmorSignal.emit(owner, "salvo", origin, first, id, LIFE);
    }

    public static Vec3 direction(Vec3 first, int index) {
        double angle = index * Math.PI / 6, c = Math.cos(angle), s = Math.sin(angle);
        return new Vec3(first.x * c - first.z * s, 0, first.x * s + first.z * c);
    }

    private record Impact(int lane, double distance, LivingEntity target) {}

    /** Sample the whole step before resolving damage. Even a lethal point-blank hit must
     * occlude the other eleven lanes this tick. Resolve nearer contacts first for the cap. */
    boolean advance() {
        List<Impact> contacts = new ArrayList<>();
        for (int i = 0; i < COUNT; i++) {
            if ((stopped & (1 << i)) != 0) continue;
            Vec3 from = origin.add(directions[i].scale(age * STEP));
            Impact impact = sweep(i, from, directions[i]);
            if (impact != null) {
                stopped |= 1 << i;
                contacts.add(impact);
            }
        }
        contacts.sort(Comparator.comparingDouble(Impact::distance));
        for (Impact impact : contacts) {
            int i = impact.lane;
            Vec3 dir = directions[i];
            Vec3 point = origin.add(dir.scale(age * STEP + impact.distance));
            ArmorSignal.emit(owner, "impact", point, dir, i, id);
            LivingEntity target = impact.target;
            if (target != null && struck.size() < LIMIT && struck.add(WeaponCombat.hitId(target))) {
                // Reserve before hurt: hooks can run synchronously, including the knight's judgement.
                GuardEvents.strike(owner, target, dir);
                if (canceled) return true;
            }
        }
        return ++age == LIFE || stopped == (1 << COUNT) - 1;
    }

    void cancel() {
        canceled = true;
    }

    private Impact sweep(int lane, Vec3 from, Vec3 dir) {
        ServerLevel level = owner.serverLevel();
        AABB bounds = new AABB(from, from.add(dir.scale(STEP))).inflate(RADIUS + 1e-7);
        // Never load a chunk for a spear or continue into unknown terrain.
        for (int x = Mth.floor(bounds.minX) >> 4; x <= Mth.floor(bounds.maxX) >> 4; x++) {
            for (int z = Mth.floor(bounds.minZ) >> 4; z <= Mth.floor(bounds.maxZ) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return new Impact(lane, 0, null);
            }
        }
        double nearest = MISS;
        for (var shape : level.getBlockCollisions(null, bounds)) {
            for (AABB box : shape.toAabbs()) {
                nearest = Math.min(nearest, contact(box, from, dir));
                if (nearest == 0) return new Impact(lane, 0, null);
            }
        }
        LivingEntity hit = null;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds)) {
            double distance = contact(target.getBoundingBox(), from, dir);
            // Terrain wins a tie. Already struck bodies still stop other spears.
            if (distance < nearest - EPS && WeaponCombat.canHit(owner, target)) {
                nearest = distance;
                hit = target;
            }
        }
        return nearest == MISS ? null : new Impact(lane, nearest, hit);
    }

    /** Exact horizontal sphere sweep. At this fixed Y, the expanded box is a rounded
     * rectangle. Testing only an inflated AABB catches enemies outside the corner radius. */
    static double contact(AABB box, Vec3 from, Vec3 dir) {
        double dy = from.y - Mth.clamp(from.y, box.minY, box.maxY);
        double r2 = RADIUS * RADIUS - dy * dy;
        if (r2 < -EPS) return MISS;
        double dx = from.x - Mth.clamp(from.x, box.minX, box.maxX);
        double dz = from.z - Mth.clamp(from.z, box.minZ, box.maxZ);
        if (dx * dx + dz * dz <= r2 + EPS) return 0;

        double r = Math.sqrt(Math.max(0, r2));
        double best = MISS;
        if (Math.abs(dir.x) > EPS) {
            double t = ((dir.x > 0 ? box.minX - r : box.maxX + r) - from.x) / dir.x;
            double z = from.z + t * dir.z;
            if (t >= 0 && z >= box.minZ && z <= box.maxZ) best = t;
        }
        if (Math.abs(dir.z) > EPS) {
            double t = ((dir.z > 0 ? box.minZ - r : box.maxZ + r) - from.z) / dir.z;
            double x = from.x + t * dir.x;
            if (t >= 0 && x >= box.minX && x <= box.maxX) best = Math.min(best, t);
        }
        for (int corner = 0; corner < 4; corner++) {
            double x = ((corner & 1) == 0 ? box.minX : box.maxX) - from.x;
            double z = ((corner & 2) == 0 ? box.minZ : box.maxZ) - from.z;
            double perpendicular = x * dir.z - z * dir.x;
            double square = r2 - perpendicular * perpendicular;
            if (square < -EPS) continue;
            double t = x * dir.x + z * dir.z - Math.sqrt(Math.max(0, square));
            if (t >= 0) best = Math.min(best, t);
        }
        return best <= STEP + EPS ? Math.min(STEP, best) : MISS;
    }
}
