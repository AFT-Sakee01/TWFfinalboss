package dev.twf.finalboss.boss.armor.stars;

import dev.twf.finalboss.boss.ApocalypseKnight;
import dev.twf.finalboss.boss.GarrisonBolt;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.ArmorSignal;
import dev.twf.finalboss.boss.armor.guard.StarGuard;
import dev.twf.finalboss.combat.WeaponCombat;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Server thread only. No packets from clients carry contacts, star counts or time. */
public final class StarCatch {
    private StarCatch() {}
    private static final Map<ServerPlayer,StarWatch> WATCHES=new IdentityHashMap<>();
    // Avoid checking four equipment slots per bullet for an unarmored pilot.
    private static final Map<ServerPlayer,Long> idle=new IdentityHashMap<>();
    private static DamageSource flight;
    private static ServerPlayer recipient;

    /** Scope the exact mobAttack instance, even through nested hurt events. */
    public static void hurt(ServerPlayer p,DamageSource source,float damage) {
        var old=flight;
        var previous=recipient;
        flight=source;
        recipient=p;
        try { p.hurt(source,damage); }
        finally { flight=old; recipient=previous; }
    }

    static boolean hostile(ServerPlayer p,Entity enemy) {
        if(!(enemy instanceof LivingEntity living) || living==p || living.level()!=p.level()
                || living.isSpectator() || p.isAlliedTo(living) || living.isAlliedTo(p)
                || living instanceof OwnableEntity pet && pet.getOwnerUUID()!=null
                || living instanceof ApocalypseKnight boss && boss.armorPractice()) return false;
        if(living instanceof ServerPlayer other) return other.canHarmPlayer(p);
        return living instanceof Enemy || living instanceof Mob mob && mob.getTarget()==p;
    }
    private static boolean attack(ServerPlayer p,DamageSource source) {
        return !ArmorGear.exempt(source) && !WeaponCombat.isSkillDamage(source)
                && hostile(p,source.getEntity()) && !ApocalypseKnight.armorPractice(p);
    }

    public static boolean isProjectile(ServerPlayer victim,DamageSource source) {
        if(!attack(victim,source) || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        if(source==flight && victim==recipient) return true;
        Entity direct=source.getDirectEntity();
        if(direct instanceof Projectile shot) return VanillaShots.physical(shot);
        return direct instanceof GarrisonBolt || direct!=source.getEntity() && source.is(DamageTypeTags.IS_PROJECTILE);
    }

    private static boolean valid(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isCreative()
                && !ApocalypseKnight.armorPractice(p);
    }
    private static StarWatch refresh(ServerPlayer p) {
        boolean live=valid(p);
        boolean helmet=live && ArmorGear.worn(p,EquipmentSlot.HEAD);
        boolean pair=live && ArmorGear.count(p)>=2 && !StarGuard.active(p);
        if(!pair && !helmet) { remove(p); return null; }
        idle.remove(p);
        StarWatch watch=WATCHES.computeIfAbsent(p,StarWatch::new);
        watch.now=p.level().getGameTime();
        watch.helmet=helmet;
        if(watch.pair && !pair) watch.reset();
        watch.pair=pair;
        if(watch.ledger.expire(watch.now)) watch.sync(false);
        return watch;
    }

    public static StarWatch watch(ServerPlayer p,LivingEntity shooter) {
        long tick=p.level().getGameTime();
        var skipped=idle.get(p);
        if(skipped!=null && skipped==tick || !hostile(p,shooter)) return null;
        var state=WATCHES.get(p);
        if(state!=null && state.now==tick) return state;
        state=refresh(p);
        if(state==null) idle.put(p,tick);
        return state;
    }

    public static int count(ServerPlayer p) {
        var watch=refresh(p);
        return watch==null?0:watch.ledger.count();
    }
    public static boolean spend(ServerPlayer p) {
        var watch=refresh(p);
        if(watch==null || !watch.pair || !watch.ledger.spend()) return false;
        watch.arrows.clear();
        watch.pair=false;
        watch.sync(false);
        return true;
    }

    static void perfect(ServerPlayer p) {
        var watch=refresh(p);
        if(watch!=null && watch.pair && watch.ledger.gain(watch.now)) watch.sync(true);
    }

    static void block(ServerPlayer p,DamageSource source) {
        if(!p.isBlocking() || !attack(p,source)) return;
        int elapsed=p.getTicksUsingItem();
        if(elapsed>=0 && elapsed<8) perfect(p);
        else combat(p);
    }
    private static void combat(ServerPlayer p) {
        var watch=WATCHES.get(p);
        if(watch!=null && watch.pair) watch.ledger.combat(p.level().getGameTime());
    }
    static void damage(LivingEntity victim,DamageSource source) {
        if(ArmorGear.exempt(source)) return;
        if(victim instanceof ServerPlayer p && hostile(p,source.getEntity())) combat(p);
        if(source.getEntity() instanceof ServerPlayer p && hostile(p,victim)) combat(p);
    }

    static void track(ServerPlayer observer,ServerPlayer owner) {
        int n=count(owner);
        if(n>0) ArmorSignal.to(observer,owner,"stars",owner.position(),Vec3.ZERO,n,0);
    }
    static void end(ServerPlayer p) {
        var watch=refresh(p);
        if(watch==null) return;
        VanillaShots.sample(watch);
        if(watch.pair && watch.ledger.settle(watch.now)) watch.sync(true);
        watch.flush();
    }
    static void equipment(ServerPlayer p) {
        idle.remove(p);
        if(WATCHES.containsKey(p)) refresh(p);
    }
    static void remove(ServerPlayer p) {
        idle.remove(p);
        StarWatch watch=WATCHES.remove(p);
        if(watch!=null) {
            watch.helmet=false;
            watch.flush();
            watch.reset();
        }
    }
    static void stop() { idle.clear(); WATCHES.clear(); VanillaShots.clear(); }
}
