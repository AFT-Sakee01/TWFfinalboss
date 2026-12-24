package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;

import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Independent of the rider's cast clock. Each effect owns its remaining flight,
 * including during a recovery, change of phase or the start of the next move. */
final class Airborne {
    private final ApocalypseKnight boss;
    private final Deque<BooleanSupplier> active=new ArrayDeque<>();
    private Map<UUID,Vec3> previous=new HashMap<>(), now=new HashMap<>();

    Airborne(ApocalypseKnight boss) { this.boss=boss; }
    void add(BooleanSupplier step) { active.addLast(step); }
    boolean active() { return !active.isEmpty(); }
    void clear() { active.clear(); previous.clear(); now.clear(); }
    Vec3 before(ServerPlayer p) {
        var at=p.getBoundingBox().getCenter();
        var old=previous.get(p.getUUID());
        return old!=null && old.distanceToSqr(at)<16?old:at;
    }
    void tick() {
        var swap=previous;
        previous=now; now=swap; now.clear();
        if(active() || boss.airBattle() || boss.showing())
            for(var p:boss.targets()) now.put(p.getUUID(),p.getBoundingBox().getCenter());
        for(int n=active.size();n>0 && !active.isEmpty();n--) {
            var step=active.removeFirst();
            boolean more=step.getAsBoolean();
            if(boss.isRemoved()) { clear(); return; }
            if(more) active.addLast(step);
        }
    }

    void launch(AerialCast cast,ServerPlayer personal,int wave,float damage,int variant,Vec3 a,Vec3 b) {
        int key=Outbound.key(cast.id,wave,variant);
        var group=cast.group(wave);
        var box=boss.arena.flight.bounds();
        var volley=new Outbound(box,a,b,key);
        group.attach();
        if(volley.last<=0) { group.release(); return; }
        int first=group.reserve(volley.shots.size());
        add(new BooleanSupplier() {
            int age;
            @Override public boolean getAsBoolean() {
                age++;
                var targets=boss.targets();
                if(personal!=null && !targets.contains(personal)) { group.release(); return false; }
                Fx channel=personal==null?boss.fx():boss.personalFx(personal);
                channel.shape(Fx.Kind.OUTBOUND,a,b,key,age);
                for(var p:targets) {
                    if(personal!=null && p!=personal || boss.inFinale() || cast.struck(p,wave)) continue;
                    if(volley.hit(before(p),p.getBoundingBox().getCenter(),age,StarCatch.watch(p,boss),group,first)) {
                        if(volley.whips==null) cast.projectile(p,wave,damage);
                        else cast.hit(p,wave,damage);
                    }
                }
                if(age>=volley.last) group.release();
                return age<volley.last;
            }
        });
    }
}
