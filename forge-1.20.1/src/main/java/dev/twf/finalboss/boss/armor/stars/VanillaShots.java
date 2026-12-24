package dev.twf.finalboss.boss.armor.stars;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Loaded entity sections around equipped players only. Observe completed motion, not a
 * predicted exit. An arrow in a block can retain a nonzero velocity for many ticks. */
final class VanillaShots {
    private VanillaShots() {}
    private static final Set<Projectile> stopped=Collections.newSetFromMap(new WeakHashMap<>());
    static void impact(Projectile shot) { if(!shot.level().isClientSide) stopped.add(shot); }
    static void clear() { stopped.clear(); }

    static boolean physical(Projectile shot) {
        return !(shot instanceof FishingHook || shot instanceof ThrownEnderpearl
                || shot instanceof ThrownExperienceBottle || shot instanceof Snowball
                || shot instanceof ThrownEgg || shot instanceof FireworkRocketEntity
                || shot instanceof AbstractArrow arrow && arrow.isNoPhysics());
    }

    static void sample(StarWatch watch) {
        var p=watch.player;
        // ProjectileUtil uses the victim bounds inflated by 0.3 for entity hits.
        AABB box=p.getBoundingBox().inflate(.3F);
        for(Projectile shot:p.level().getEntitiesOfClass(Projectile.class,box.inflate(watch.helmet?48:8))) {
            if(shot.isRemoved() || !physical(shot) || shot.getDeltaMovement().lengthSqr()<1e-9
                    || stopped.contains(shot) || !StarCatch.hostile(p,shot.getOwner())) continue;
            Vec3 b=shot.position();
            if(shot.tickCount>0) {
                double travel=b.distanceToSqr(shot.xo,shot.yo,shot.zo);
                if(travel<1e-12) continue; // includes embedded arrows restored from disk
                if(watch.pair && travel<64 && box.distanceToSqr(b)<64)
                    watch.single(shot,box,new Vec3(shot.xo,shot.yo,shot.zo),b);
            }
            if(watch.helmet) predict(watch,shot,box);
        }
    }

    private static void predict(StarWatch watch,Projectile shot,AABB box) {
        Vec3 v=shot.getDeltaMovement(), a=shot.position();
        double gravity=shot.isNoGravity()?0:shot instanceof AbstractArrow?.05:
                shot instanceof ThrownPotion?.05:shot instanceof ThrowableProjectile?.03:0;
        double drag=shot instanceof AbstractArrow && shot.isInWater()?
                (shot instanceof ThrownTrident?.99:.6):shot instanceof AbstractHurtingProjectile?.95:.99;
        Vec3 thrust=shot instanceof AbstractHurtingProjectile fire?
                new Vec3(fire.xPower,fire.yPower,fire.zPower):Vec3.ZERO;
        double reach=v.length()*StarWatch.HORIZON+(gravity+thrust.length())*66+1;
        if(box.distanceToSqr(a)>reach*reach) return;
        // Simulate drag and gravity first. Only raycast paths that really reach the box.
        Vec3[] route=new Vec3[StarWatch.HORIZON+1];
        route[0]=a;
        for(int t=1;t<=StarWatch.HORIZON;t++) {
            Vec3 b=a.add(v);
            Vec3 contact=box.clip(a,b).orElse(null);
            route[t]=contact==null?b:contact;
            if(contact!=null) {
                for(int i=1;i<=t;i++) {
                    Vec3 start=route[i-1],end=route[i];
                    if(!StarWatch.clear(shot,start,end)) return;
                    if(!(shot instanceof AbstractArrow arrow && arrow.getPierceLevel()>0)
                            && ProjectileUtil.getEntityHitResult(shot.level(),shot,start,end,
                                new AABB(start,end).inflate(1),
                                e->e!=watch.player && e!=shot.getOwner() && e.isPickable() && !e.isSpectator())!=null) return;
                }
                watch.incoming(shot.position(),shot.getDeltaMovement(),t-1+a.distanceTo(contact)/v.length());
                return;
            }
            v=v.add(thrust).scale(drag).add(0,-gravity,0);
            a=b;
        }
    }
}
