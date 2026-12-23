package dev.twf.finalboss.boss;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Active encounter only. Never infer an offence from a firing angle, a missed attack or staying still. */
final class TowerJudgement {
    private static final int AIR_GRACE=24, WARNING=20, MEMORY=120;
    private static final int FIELD_GRACE=60, PULSE=20, FIELD_DAMAGE=20;
    private static final int VIOLET=0xc092ff, RED=0xff3859;
    private final ApocalypseKnight boss;
    private final Map<UUID,Watch> watches=new HashMap<>();
    private final Map<Projectile,Shot> shots=new WeakHashMap<>();

    private enum Fault {
        AIR("禁空，立即降落"), ESCAPE("战斗中不能离场"), BUILD("战斗中禁止垫方块");
        final String warning;
        Fault(String warning) { this.warning=warning; }
    }
    private record Shot(UUID owner,int tick,int slot,Fault fault,boolean outside) {}
    private static final class Watch {
        int air, until;
        boolean entered;
        int exposed;
        final Map<Fault,Integer> warnings=new EnumMap<>(Fault.class);
    }

    TowerJudgement(ApocalypseKnight boss) { this.boss=boss; }
    void reset(ServerPlayer p) { watches.remove(p.getUUID()); }
    void clear() { watches.clear(); shots.clear(); }
    private Watch watch(ServerPlayer p) {
        return watches.computeIfAbsent(p.getUUID(),id->new Watch());
    }
    private boolean member(ServerPlayer p) { return boss.arena.slots.containsKey(p.getUUID()); }
    boolean inBattle(ServerPlayer p) {
        if(boss.arena==null || p.level()!=boss.level() || !p.isAlive() || p.isRemoved()
                || p.isSpectator() || !member(p)) return false;
        return boss.rotation.phase>=4 ? boss.arena.flight.contains(p.position())
                : boss.arena.contains(boss.siteOf(p),p.position());
    }
    void entered(ServerPlayer p) {
        if(inBattle(p)) watch(p).entered=true;
    }
    boolean active(ServerPlayer p) {
        return boss.range==null && boss.arena!=null && boss.countdown==0 && boss.isAlive() && !boss.isRemoved()
                && !p.isCreative() && !p.isSpectator() && p.isAlive() && !p.isRemoved()
                && p.level()==boss.level() && member(p);
    }
    private static double range(Vec3 d) { return Math.max(Math.abs(d.x),Math.abs(d.z)); }
    private static boolean flying(ServerPlayer p) {
        return p.getAbilities().flying || p.isFallFlying() || p.isPassenger();
    }
    private boolean far(int slot,Vec3 pos,Vec3 d) {
        if(boss.airBattle()) {
            // A fall from the highest spire can cross almost four blocks in one tick.
            // Let the guard catch that overshoot without counting it as an escape.
            var sky=boss.arena.flight;
            return !sky.contains(pos.y<sky.minY()?pos.add(0,2,0):pos,2);
        }
        if(range(d)>boss.arena.radius(slot)+2 || d.y< -2 || d.y>4.5) return true;
        return slot==0 && boss.arena.natural && !boss.arena.onDeck(pos)
                && boss.arena.nearestDeck(pos).distanceToSqr(pos)>4;
    }

    // A field pulse has its own clock, independent of ordinary projectile immunity.
    private void field(ServerPlayer p,Watch w,boolean below) {
        int elapsed=w.exposed++;
        boolean burning=elapsed>=FIELD_GRACE;
        int tint=burning?RED:VIOLET;
        var fx=boss.personalFx(p);
        fx.ring(p.position().add(0,.14,0),1.8-.8*(elapsed%PULSE)/PULSE,tint);
        if(elapsed%PULSE!=0) return;
        String instruction=below?"低空力场 · 升至塔面以上":"离开战场 · 返回战斗平台";
        boss.hint(p,(burning?"§c":"§d")+instruction+
                (burning?"  §c每秒 "+FIELD_DAMAGE+" 点伤害":"  §f"+(FIELD_GRACE-elapsed)/PULSE+" 秒后受伤"));
        if(burning) {
            fx.burst(p.getBoundingBox().getCenter(),tint);
            // The field is an arena penalty, independent of the knight's attack multiplier.
            boss.hurtByField(p,FIELD_DAMAGE);
        }
    }

    // Return true while the player is off their assigned roof but inside
    // the castle. Let them get back under their own control during grace.
    boolean sample(ServerPlayer p) {
        boolean real=active(p);
        boolean preview=boss.demo() && !boss.showing();
        if(!real && !preview) {
            if(boss.countdown>0) entered(p);
            else reset(p);
            return false;
        }
        var w=watch(p);
        int slot=boss.siteOf(p);
        boolean inside=inBattle(p);
        boolean outside=boss.rotation.phase<=3 && !inside && boss.arena.flight.contains(p.position());
        boolean below=boss.finaleAge()>=0 && p.getY()<boss.center().y;
        if(inside && !below) w.entered=true;
        if(w.entered && (outside || below)) field(p,w,below);
        else if(w.exposed!=0) {
            w.exposed=0;
            boss.hint(p,"");
        }
        if(!real || !p.isAlive()) return false;
        if(p.isPassenger()) p.stopRiding();
        if(outside) {
            w.air=0;
            return true;
        }
        Vec3 d=p.position().subtract(boss.site(slot));
        if(far(slot,p.position(),d)) {
            violation(p,w,Fault.ESCAPE,boss.tickCount);
            if(!p.isAlive()) return false;
        }
        if(boss.airBattle() || d.y<=.22 && !flying(p)) { w.air=0; return false; }
        if(++w.air==AIR_GRACE) {
            Integer earlier=w.warnings.get(Fault.AIR);
            if(earlier==null || earlier<boss.tickCount-w.air) warn(p,w,Fault.AIR);
        }
        if(w.air>=AIR_GRACE+WARNING) sentence(p,w);
        return false;
    }

    // The early phases use assigned roofs. In air combat the whole castle is legal.
    boolean teleport(ServerPlayer p,Vec3 target) {
        if(!active(p)) return false;
        int slot=boss.siteOf(p);
        if(boss.airBattle()?boss.arena.flight.contains(target):boss.arena.contains(slot,target)) return false;
        escape(p);
        return true;
    }
    boolean escape(ServerPlayer p) {
        if(!active(p)) return false;
        violation(p,watch(p),Fault.ESCAPE,boss.tickCount);
        return true;
    }

    boolean protectedSpace(BlockPos pos) {
        Vec3 block=Vec3.atCenterOf(pos);
        if(boss.airBattle()) return boss.arena.flight.contains(block,2);
        int count=boss.arena.managed?boss.arena.sites.length:1;
        for(int i=0;i<count;i++) {
            Vec3 d=block.subtract(boss.site(i));
            if(d.y>=-.5 && d.y<=6 && range(d)<=boss.arena.radius(i)+1) return true;
        }
        return false;
    }
    void building(ServerPlayer p,BlockPos pos) {
        if(!active(p)) return;
        Vec3 d=p.position().subtract(Vec3.atBottomCenterOf(pos));
        // Cancel all construction in the play volume. Only a support under the builder
        // can trigger a sentence. An accidental decoration or a wall at a distance cannot.
        if(range(d)<=1.35 && d.y>=.45 && d.y<=2.5)
            violation(p,watch(p),Fault.BUILD,boss.tickCount);
    }

    private Shot snapshot(ServerPlayer p) {
        int slot=boss.siteOf(p);
        var d=p.position().subtract(boss.site(slot));
        if(!inBattle(p) && boss.arena.flight.contains(p.position()))
            return new Shot(p.getUUID(),boss.tickCount,slot,null,true);
        if(boss.airBattle()) return new Shot(p.getUUID(),boss.tickCount,slot,
                far(slot,p.position(),d)?Fault.ESCAPE:null,!boss.arena.flight.contains(p.position()));
        boolean air=flying(p) || d.y>3 || d.y>.22 && watch(p).air>=AIR_GRACE;
        return new Shot(p.getUUID(),boss.tickCount,slot,air?Fault.AIR:far(slot,p.position(),d)?Fault.ESCAPE:null,
                !boss.arena.contains(slot,p.position()));
    }
    void launch(ServerPlayer p,Projectile projectile) {
        if(!member(p)) return;
        if(active(p)) shots.put(projectile,snapshot(p));
        else shots.put(projectile,new Shot(p.getUUID(),boss.tickCount,boss.siteOf(p),null,!inBattle(p)));
    }
    // Only a real hit can condemn the attacker. Never charge the relics' canHit() scans,
    // thorns damage, or a legal arrow because the archer moved after releasing it.
    boolean permit(ServerPlayer p,DamageSource source) {
        // Check impact as well as launch. Neither shooting from safety
        // nor retreating before an arrow or delayed relic connects is valid.
        if(!inBattle(p)) return false;
        Shot shot=source.getDirectEntity() instanceof Projectile projectile ? shots.get(projectile) : null;
        if(shot==null && source.getDirectEntity() instanceof Projectile projectile && projectile.isAddedToLevel())
            return false;
        if(shot!=null && (shot.outside || !shot.owner.equals(p.getUUID()) || shot.slot!=boss.siteOf(p))) return false;
        if(!active(p)) return true;
        var w=watch(p);
        if(boss.tickCount<w.until) return false;
        if(shot==null) shot=snapshot(p);
        if(shot.fault!=null && !source.is(DamageTypes.THORNS)) violation(p,w,shot.fault,shot.tick);
        return shot.fault==null && !shot.outside;
    }

    private void violation(ServerPlayer p,Watch w,Fault reason,int fired) {
        if(boss.tickCount<w.until) return;
        Integer warned=w.warnings.get(reason);
        if(warned==null || boss.tickCount-warned>MEMORY) warn(p,w,reason);
        else if(fired-warned>=WARNING) sentence(p,w);
    }
    private void warn(ServerPlayer p,Watch w,Fault reason) {
        w.warnings.put(reason,boss.tickCount);
        beam(p,false);
        // A second violation can kill the player. This warning must reach them in a real fight.
        p.displayClientMessage(Component.literal("§d天启锁链 · "+reason.warning+(KnightConfig.EXECUTE.get()?"，再犯处决":"")),true);
    }
    private void sentence(ServerPlayer p,Watch w) {
        if(!active(p) || boss.tickCount<w.until) return;
        w.until=boss.tickCount+20;
        boolean kill=KnightConfig.EXECUTE.get();
        beam(p,kill);
        if(!kill) {
            w.air=0;
            w.warnings.clear();
            TowerArena.move(p,boss.site(boss.siteOf(p)),180);
            return;
        }
        // Resolve immediately on the server. No projectile, shield test, or armour calculation.
        DamageSource strike=new DamageSource(boss.damageSources().genericKill().typeHolder(),boss) {
            @Override public Component getLocalizedDeathMessage(net.minecraft.world.entity.LivingEntity victim) {
                return Component.literal("").append(victim.getDisplayName()).append(" 被天启骑士裁决");
            }
        };
        p.hurt(strike,Float.MAX_VALUE);
    }
    private void beam(ServerPlayer p,boolean lethal) {
        Vec3 from=WeaponPose.visor(boss),to=p.getBoundingBox().getCenter();
        int color=lethal?RED:VIOLET, duration=lethal?14:10;
        boss.fx().cue(Fx.Cue.VERDICT,from,to,color,duration);
    }
}
