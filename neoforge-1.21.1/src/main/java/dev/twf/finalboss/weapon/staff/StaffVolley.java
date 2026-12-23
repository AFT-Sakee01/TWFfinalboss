package dev.twf.finalboss.weapon.staff;

import dev.twf.finalboss.combat.WeaponCombat;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One short-lived flight per caster. Only the moving heads are dangerous. */
final class StaffVolley {
    private final StaffNetwork.Launch launch;
    private final ResourceKey<Level> dimension;
    private final EclipseBloom bloom;
    private final EclipseBloom.Ledger hits;
    private int spent;
    private int age;

    StaffVolley(StaffNetwork.Launch launch, ResourceKey<Level> dimension, EclipseBloom bloom, Set<UUID> direct) {
        this.launch = launch;
        this.dimension = dimension;
        this.bloom = bloom;
        hits = new EclipseBloom.Ledger(direct);
    }

    void cancel() {
        StaffNetwork.near(dimension, bloom.center(), new StaffNetwork.Stops(
                launch.owner(), launch.fired(), 0, 0, 0, null, true));
    }

    boolean advance(ServerPlayer owner, long now) {
        if (owner.level().dimension() != dimension || !owner.isAlive() || owner.isRemoved()
                || owner.isSpectator() || owner.isChangingDimension() || owner.hasDisconnected()) {
            cancel();
            return false;
        }
        if (now <= launch.fired() + age) return true;
        StaffRays rays = new StaffRays(owner);
        while (age < EclipseBloom.END && launch.fired() + age < now) {
            age++;
            if (!step(owner, rays)) return false;
        }
        return age < EclipseBloom.END;
    }

    private boolean step(ServerPlayer owner, StaffRays rays) {
        int stopped = 0, struck = 0;
        float[] fractions = new float[EclipseBloom.COUNT];
        for (int i = 0; i < EclipseBloom.COUNT && !hits.full(); i++) {
            int bit = 1 << i;
            int flight = age - EclipseBloom.delay(i);
            if ((spent & bit) != 0 || flight < 1 || flight > EclipseBloom.FLIGHT) continue;

            Vec3 from = bloom.sample(i, age - 1), to = bloom.sample(i, age);
            StaffBeam leg = rays.clip(from, to);
            Contact first = nearest(owner, rays, leg);
            if (first == null && !leg.blocked()) continue;
            Vec3 stop = leg.to();
            if (first != null && hits.claim(WeaponCombat.hitId(first.target))) {
                stop = first.point;
                struck |= bit;
                WeaponCombat.hurt(owner, first.target, EclipseBloom.DAMAGE);
            }
            stopped |= bit;
            fractions[i] = (float) (from.distanceTo(stop) / from.distanceTo(to));
        }
        spent |= stopped;
        if (stopped != 0) {
            StaffNetwork.near(dimension, bloom.center(), new StaffNetwork.Stops(
                    launch.owner(), launch.fired(), age, struck, stopped, fractions, hits.full()));
        }
        return !hits.full() && spent != (1 << EclipseBloom.COUNT) - 1;
    }

    private record Contact(LivingEntity target, Vec3 point) {}

    private Contact nearest(ServerPlayer owner, StaffRays rays, StaffBeam leg) {
        Vec3 start = leg.from(), end = leg.to();
        if (start.distanceToSqr(end) < 1.0e-10) return null;
        AABB area = new AABB(start, end).inflate(EclipseBloom.HALF_SIZE);
        Contact first = null;
        for (LivingEntity entity : owner.level().getEntitiesOfClass(LivingEntity.class, area,
                target -> WeaponCombat.canHit(owner, target) && hits.eligible(WeaponCombat.hitId(target)))) {
            AABB body = entity.getBoundingBox();
            Vec3 head = EclipseBloom.contact(start, end, body);
            if (head == null || first != null && start.distanceToSqr(head) >= start.distanceToSqr(first.point)) continue;
            // The expanded hitbox may reach across a thin wall. Test the actual skin too.
            Vec3 skin = StaffBeam.nearest(body, head);
            if (!rays.clip(start, skin).blocked()) first = new Contact(entity, head);
        }
        return first;
    }
}
