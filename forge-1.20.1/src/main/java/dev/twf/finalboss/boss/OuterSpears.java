package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;
import dev.twf.finalboss.boss.armor.stars.StarVolley;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static dev.twf.finalboss.boss.SpearFlight.*;
import static java.lang.Math.*;

/** The rider owns the flying tips, including during recovery. No world entities or chunk tickets. */
final class OuterSpears {
    static final class Contacts extends HashSet<UUID> {
        final StarVolley group=new StarVolley();
    }
    static StarVolley group(Set<UUID> hits) { return hits instanceof Contacts set?set.group:null; }

    private final ApocalypseKnight boss;
    private final Deque<Wave> waves=new ArrayDeque<>();
    private int practiceTick=-1;
    private Set<UUID> practiceHits;
    OuterSpears(ApocalypseKnight boss) { this.boss=boss; }
    boolean isEmpty() { return waves.isEmpty(); }

    // Several segments are launched together around the gaps. They share one hit per target.
    Set<UUID> fire(Fx.Path path) { return fire(path,null); }

    // Staggered formations have different launch clocks, but share a damage cap.
    // Retain the same set so overlapping wing and overrun traces see each other immediately.
    Set<UUID> fire(Fx.Path path,Set<UUID> shared) {
        boss.fx().cue(path.kind(),path.from(),path.to(),path.color(),path.duration());
        // Keep the entire formation visible to trainees, without scanning or hurting spectators.
        if(boss.range!=null) {
            if(shared!=null) return shared;
            if(practiceTick!=boss.tickCount) {
                practiceHits=new HashSet<>();
                practiceTick=boss.tickCount;
            }
            return practiceHits;
        }
        Wave wave=waves.peekLast();
        if(wave==null || wave.start!=boss.tickCount) {
            wave=new Wave(shared);
            waves.addLast(wave);
        }
        wave.add(path);
        return wave.hits;
    }

    void tick() {
        if(waves.isEmpty()) return;
        for(var it=waves.iterator();it.hasNext();) {
            Wave wave=it.next();
            if(!wave.expired()) continue;
            if(wave.group!=null) wave.group.release();
            it.remove();
        }
        for(Wave wave:List.copyOf(waves)) {
            if(boss.isRemoved()) break;
            wave.tick();
        }
    }
    void clear() {
        Set<ServerPlayer> seen=new HashSet<>();
        for(Wave wave:waves) seen.addAll(wave.viewers);
        waves.clear();
        for(ServerPlayer player:seen)
            if(!player.isRemoved() && player.level()==boss.level())
                Fx.exterior(player,0,new Fx.Scene(boss.getId(),0,0,0,List.of()),List.of());
    }

    private record Row(Vec3 start,Vec3 forward) {}
    private record Trace(Vec3 a,Vec3 b,double radius,int id,boolean half) {
        boolean intersects(AABB box) {
            // Keep a margin for AABB.clip's tolerance at grazing contacts.
            double pad=radius+1e-6;
            if(max(a.x,b.x)<box.minX-pad || min(a.x,b.x)>box.maxX+pad
                    || max(a.y,b.y)<box.minY-pad || min(a.y,b.y)>box.maxY+pad
                    || max(a.z,b.z)<box.minZ-pad || min(a.z,b.z)>box.maxZ+pad) return false;
            var expanded=box.inflate(radius);
            return expanded.contains(a) || expanded.contains(b) || expanded.clip(a,b).isPresent();
        }
    }
    private static AABB bounds(List<Trace> traces) {
        Vec3 p=traces.get(0).a;
        double x0=p.x,x1=p.x,y0=p.y,y1=p.y,z0=p.z,z1=p.z;
        for(Trace trace:traces) {
            Vec3 a=trace.a, b=trace.b;
            x0=min(x0,min(a.x,b.x)); x1=max(x1,max(a.x,b.x));
            y0=min(y0,min(a.y,b.y)); y1=max(y1,max(a.y,b.y));
            z0=min(z0,min(a.z,b.z)); z1=max(z1,max(a.z,b.z));
        }
        return new AABB(x0,y0,z0,x1,y1,z1);
    }

    private final class Wave {
        final int start=boss.tickCount;
        final Fx.Scene scene=new Fx.Scene(boss.getId(),0,boss.radius(),boss.arena.natural?Fx.Scene.CASTLE_ROOF:0,
                boss.arena.managed?List.of(boss.arena.sites):List.of(boss.center()));
        final Set<UUID> hits;
        final Set<ServerPlayer> viewers=new HashSet<>();
        final List<Fx.Path> paths=new ArrayList<>();
        final List<Row> row=new ArrayList<>();
        final List<Wing> wings=new ArrayList<>();
        CastleBarrage.Plan rain;
        int release,life,crossing;

        final StarVolley group;
        final int base;
        Wave(Set<UUID> shared) {
            hits=shared==null?new Contacts():shared;
            group=group(hits);
            if(group!=null) group.attach();
            base=group==null?0:group.reserve(65536);
        }

        void add(Fx.Path shot) {
            paths.add(shot);
            if(shot.kind()!=Fx.Cue.VOLLEY) {
                rain=CastleBarrage.plan(scene,shot);
                life=shot.duration();
                return;
            }
            release=SpearFlight.release(shot);
            crossing=SpearFlight.crossing(shot);
            life=shot.duration()+END-CROSS;
            int count=count(shot.from().distanceTo(shot.to()));
            Vec3 forward=front(shot);
            for(int i=0;i<count;i++) {
                double u=(i+.5)/count;
                Vec3 start=shot.from().lerp(shot.to(),u).add(0,LIFT+height(i,sin(PI*u)),0);
                row.add(new Row(start,forward));
            }
            for(int sign:new int[]{-1,1}) {
                var w=wing(scene,shot,sign);
                if(w!=null) wings.add(w);
            }
        }
        boolean expired() { return boss.tickCount-start>=life; }

        void tick() {
            int age=boss.tickCount-start;
            // Participants already received the cast through their normal batch. Others get the
            // same geometry once, with a time offset if they arrived after launch.
            viewers.removeIf(p->p.isRemoved() || p.level()!=boss.level());
            for(ServerPlayer p:boss.world().players()) {
                if(boss.arena.slots.containsKey(p.getUUID()) || p.isRemoved() || p.distanceToSqr(boss.center())>128*128) continue;
                if(viewers.add(p)) Fx.exterior(p,age,scene,paths);
            }
            double t=rain==null?clock(crossing,age-release):age;
            if(t<0 || rain==null && t>=BREAK) return;
            double multiplier=KnightConfig.OUTER.get();
            if(multiplier==0) return;
            var traces=new ArrayList<Trace>();
            int id=base;
            if(rain!=null) {
                for(var lance:rain.lances()) {
                    id++;
                    double a=(age-lance.fired())/lance.travel();
                    double b=(age+1-lance.fired())/lance.travel();
                    if(a>=1 || b<=0) continue;
                    double mid=(max(0,a)+min(1,b))*.5, width=lance.large()?.44:.31;
                    Vec3 knee=lance.point(mid);
                    traces.add(new Trace(lance.point(max(0,a)),knee,width,id,true));
                    traces.add(new Trace(knee,lance.point(min(1,b)),width,id,true));
                }
            } else {
                double next=clock(crossing,age-release+1);
                if(t>=CROSS) {
                    double a=advance(scene.radius(),t),b=advance(scene.radius(),next);
                    for(Row s:row) traces.add(new Trace(s.start.add(s.forward.scale(a)),s.start.add(s.forward.scale(b)),.26,++id,false));
                }
                id=base+32768;
                for(var wing:wings) for(int i=0;i<WINGS;i++) {
                    id++;
                    double begin=max(t,wingDelay(i));
                    if(next<=begin) continue;
                    Vec3 knee=wing.tip(i,(begin+next)*.5);
                    traces.add(new Trace(wing.tip(i,begin),knee,.25,id,true));
                    traces.add(new Trace(knee,wing.tip(i,next),.25,id,true));
                }
            }
            if(traces.isEmpty()) return;
            AABB area=bounds(traces);
            // Keep the original entity query and the exact first-hit order. Only observe
            // players in range of the exterior tips, excluding the protected deck.
            if(group!=null) for(ServerPlayer p:boss.world().players()) {
                if(hits.contains(p.getUUID()) || protectedFloor(p.position()) || area.distanceToSqr(p.position())>96*96) continue;
                var watch=StarCatch.watch(p,boss);
                if(watch==null) continue;
                for(Trace tr:traces) {
                    var box=p.getBoundingBox().inflate(tr.radius);
                    watch.box(group,tr.id,box,tr.a,tr.b);
                    if(watch.listening()) watch.straightBox(box,tr.b,tr.b.subtract(tr.a).scale(tr.half?2:1),life-age-1,null);
                }
            }
            float playerDamage=(float)((rain==null?PatternCast.WALL_DAMAGE:PatternCast.PIN_DAMAGE)*multiplier);
            float mobDamage=(float)((rain==null?10:9)*multiplier);
            for(var target:boss.world().getEntitiesOfClass(LivingEntity.class,area.inflate(.5))) {
                if(boss.isRemoved() || waves.isEmpty()) return;
                if(target==boss || !target.isAlive() || !target.isAttackable() || target.isSpectator()
                        || target instanceof ServerPlayer p && p.isCreative() || hits.contains(target.getUUID())
                        || protectedFloor(target.position())) continue;
                for(Trace trace:traces) if(trace.intersects(target.getBoundingBox())) {
                    hits.add(target.getUUID());
                    if(target instanceof ServerPlayer p) {
                        var watch=StarCatch.watch(p,boss);
                        if(watch!=null && group!=null) watch.hit(group);
                        boss.hurtProjectile(p,playerDamage);
                    }
                    else target.hurt(boss.damageSources().mobAttack(boss),mobDamage);
                    break;
                }
            }
        }
        private boolean protectedFloor(Vec3 feet) {
            for(int i=0;i<scene.sites().size();i++) {
                Vec3 c=scene.sites().get(i);
                if(feet.y>=c.y-.7 && feet.y<=c.y+4 &&
                        max(abs(feet.x-c.x),abs(feet.z-c.z))<=scene.radius(i)+.5) return true;
            }
            return false;
        }
    }
}
