package dev.twf.finalboss.boss;

import dev.twf.finalboss.boss.armor.stars.StarCatch;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The wing releases a seeker once. Its flight belongs to the arena, including
 * during recovery and the next attack. Tower cover burns out the warhead. */
final class HunterSalvo {
    private static final int GOLD=0xffc355, ROSE=0xff5999, RED=0xff403c;
    static final int SPENT=0x89cfee;
    private final AerialCast cast;
    private final ApocalypseKnight boss;
    private final boolean eclipse;
    private final List<Bolt> bolts=new ArrayList<>();
    private final UUID[] locks=new UUID[3];
    private ServerPlayer pilot;
    final BridgeWard ward;

    HunterSalvo(AerialCast cast,boolean eclipse) {
        this.cast=cast;
        boss=cast.boss;
        this.eclipse=eclipse;
        pilot=boss.focus();
        ward=new BridgeWard(cast);
    }

    static boolean skill(int id) { return id==606 || id==706; }
    static int launch(boolean eclipse,int wave) { return eclipse?20+wave*30:24+wave*34; }
    private static Vec3 body(ServerPlayer p) { return p.getBoundingBox().getCenter(); }
    private static Vec3 limited(Vec3 v,double length) {
        return v.lengthSqr()>length*length?v.normalize().scale(length):v;
    }
    private static boolean valid(ServerPlayer p,List<ServerPlayer> roster) {
        return p!=null && roster.contains(p) && p.isAlive() && !p.isSpectator() && !p.isRemoved();
    }
    private void wheel(int t) {
        double angle=(eclipse?-1:1)*(.039*t+.7);
        Vec3 focus=body(pilot);
        Vec3 aim=focus.add(23*cos(angle),7+5*sin(1.6*angle),23*sin(angle));
        Vec3 step=limited(aim.subtract(boss.position()),2.35);
        boss.pose(boss.arena.flight.clamp(boss.position().add(step),1),focus,true);
    }
    void tick(int t) {
        var roster=boss.targets();
        if(roster.isEmpty()) return;
        if(!valid(pilot,roster)) pilot=boss.focus();
        for(int wave=0;wave<3;wave++) {
            int until=launch(eclipse,wave)-t;
            if(until!=20) continue;
            var order=boss.aim.order();
            for(int i=0;i<order.size();i++) {
                var p=order.get((wave+i)%order.size());
                if(p.distanceToSqr(boss)<=52*52) { pilot=p; break; }
            }
            locks[wave]=pilot.getUUID();
            boss.aim.mark(pilot,52);
            boolean lit=ward.light(wave,pilot);
            String action=ward.charged()?"钟纹已亮，躲完三轮再反击":
                    lit?"弹头转红后，引向蓝钟纹":"红光时急转，或绕塔截断";
            boss.hint((eclipse?"§d":"§6")+cast.name()+"  "+(wave+1)+"/3  §f"+action);
            boss.soundAtEar(pilot,SoundEvents.AMETHYST_BLOCK_CHIME,1.4f);
        }
        wheel(t);
        int activeWaves=0;
        for(var b:bolts) if(!b.spent) activeWaves|=1<<b.wave;
        for(int wave=0;wave<3;wave++) {
            int until=launch(eclipse,wave)-t;
            if(until>20 || until<0 || !pilot.getUUID().equals(locks[wave])) continue;
            activeWaves|=1<<wave;
            Vec3 origin=boss.position().add(0,1.84,0);
            if(until>0) {
                boss.fx().shape(Fx.Kind.HUNTER_MARK,origin,body(pilot),eclipse?ROSE:GOLD,until);
                continue;
            }
            Vec3 forward=body(pilot).subtract(origin).normalize();
            if(forward.lengthSqr()<.5) forward=new Vec3(0,0,1);
            Vec3 wing=Starfall.tangent(forward), up=wing.cross(forward);
            int count=eclipse?4:2;
            for(int j=0;j<count;j++) {
                double angle=2*PI*j/count+(wave%2==0?.58:-.58);
                Vec3 outward=Starfall.radial(wing,up,angle,1);
                Vec3 port=origin.add(outward.scale(1.45));
                // Never spawn a projectile on the other side of a thin wall.
                if(blocked(origin,port)) port=origin;
                var bolt=new Bolt(pilot,wave,j,port,outward.add(forward.scale(.38)).normalize());
                // The arena advances before a new attack sample is generated,
                // so supply the first segment immediately at the wing.
                if(bolt.advance(false)) {
                    if(bolts.isEmpty()) boss.airborne.add(this::advance);
                    bolts.add(bolt);
                }
            }
            boss.sound(origin,SoundEvents.TRIDENT_RIPTIDE_3.value(),eclipse?1.26f:1.03f);
            boss.soundAtEar(pilot,SoundEvents.TRIDENT_THROW.value(),1.18f);
            boss.fx().burst(origin,eclipse?ROSE:GOLD);
        }
        ward.draw(t,activeWaves);
        if(!boss.showing()) for(var p:roster) alert(p);
    }

    private boolean advance() {
        var roster=boss.targets();
        // Both sides of one pincer commit together. Without this, turning in
        // response to the first red head can be caught by its still-tracking twin.
        int commit=0;
        for(var b:bolts) {
            if(!b.spent && (boss.inFinale() || !valid(b.target,roster))) b.spent=true;
            if(!b.spent && !b.red && b.ready()) commit|=b.pair();
        }
        int trigger=commit;
        bolts.removeIf(b->!b.advance((trigger & b.pair())!=0));
        if(!boss.showing() && (boss.cast!=cast || cast.t>=AerialCast.duration(cast.id)))
            for(var p:roster) alert(p);
        return !bolts.isEmpty();
    }

    private void alert(ServerPlayer p) {
        Bolt closest=null;
        int count=0;
        for(var b:bolts) {
            if(b.spent || b.target!=p || b.red && b.heading.dot(body(p).subtract(b.pos))<=0) continue;
            count++;
            if(closest==null || b.red && !closest.red || b.red==closest.red &&
                    b.pos.distanceToSqr(body(p))<closest.pos.distanceToSqr(body(p))) closest=b;
        }
        if(closest!=null) boss.personalFx(p).shape(Fx.Kind.HUNTER_ALERT,closest.pos,
                closest.red?closest.pos.add(closest.heading.scale(14)):body(p),closest.tint(),closest.red?-count:count);
    }
    private boolean blocked(Vec3 a,Vec3 b) {
        return collision(boss,a,b)!=null;
    }
    static BlockHitResult collision(ApocalypseKnight boss,Vec3 a,Vec3 b) {
        // A diagonal segment can cross a chunk other than the two endpoints.
        // Never load terrain along an outbound flight just to check for cover.
        var chunks=boss.world().getChunkSource();
        for(int x=Mth.floor(min(a.x,b.x)-1e-5)>>4;x<=Mth.floor(max(a.x,b.x)+1e-5)>>4;x++)
            for(int z=Mth.floor(min(a.z,b.z)-1e-5)>>4;z<=Mth.floor(max(a.z,b.z)+1e-5)>>4;z++)
                if(!chunks.hasChunk(x,z)) return null;
        var hit=boss.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,boss));
        return hit.getType()==HitResult.Type.MISS?null:hit;
    }

    private final class Bolt {
        final ServerPlayer target;
        final int wave,slot;
        Vec3 pos,heading,velocity=Vec3.ZERO;
        boolean red,spent;
        int age;
        Bolt(ServerPlayer p,int wave,int slot,Vec3 pos,Vec3 heading) {
            this.target=p; this.wave=wave; this.slot=slot; this.pos=pos; this.heading=heading;
            cast.group(wave).attach();
        }
        int tint() { return spent?SPENT:red?RED:eclipse?ROSE:GOLD; }
        private int color() { return tint()|((wave*4+slot)<<24); }
        int pair() { return 1<<(wave*2+(eclipse?slot%2:0)); }
        // The high / low pincer takes a wider arc. Its warning follows the
        // first crossing so a pilot has time to change altitude between pairs.
        int spread() { return eclipse?(slot%2==0?5:14):6; }
        boolean ready() {
            return age>=47 || age>=spread()+5 && pos.distanceTo(body(target))<=(eclipse?13.5:13);
        }
        boolean advance(boolean commit) {
            age++;
            Vec3 now=spent?pos:body(target), before=spent?pos:boss.airborne.before(target);
            double speed=eclipse?1.50:1.30;
            if(!spent && !red) {
                velocity=velocity.lerp(limited(now.subtract(before),.86),.52);
                double distance=pos.distanceTo(now);
                if(age<=spread()) speed=.89;
                else {
                    double lead=min(12,distance/speed);
                    Vec3 aim=now.add(velocity.scale(lead)).subtract(pos).normalize();
                    if(aim.lengthSqr()>.9) {
                        Vec3 bend=aim.subtract(heading.scale(heading.dot(aim)));
                        double angle=min(atan2(bend.length(),heading.dot(aim)),eclipse?.21:.164);
                        if(bend.lengthSqr()<1e-8) bend=Starfall.tangent(heading);
                        heading=heading.scale(cos(angle)).add(bend.normalize().scale(sin(angle))).normalize();
                    }
                    if(commit) {
                        red=true;
                        if(aim.lengthSqr()>.9 && heading.dot(aim)>.92) heading=aim;
                        if(slot==0 || eclipse && slot==1)
                            boss.soundAtEar(target,SoundEvents.TRIDENT_RETURN,1.84f);
                    }
                }
            }
            Vec3 next=pos.add(heading.scale(speed));
            boolean hit=!spent && AerialCast.crosses(before,now,pos,next,eclipse?1.13:1.03)
                    && !blocked(pos,now);
            BlockHitResult contact=!hit && !spent ? collision(boss,pos,next):null;
            if(!spent && !hit && contact==null && !cast.struck(target,wave)) {
                var watch=StarCatch.watch(target,boss);
                if(watch!=null) {
                    double radius=eclipse?1.13:1.03;
                    watch.sphere(cast.group(wave),slot,before,now,pos,next,radius);
                    watch.line(next,next.subtract(pos),now,radius,12,boss);
                }
            }
            if(contact!=null) {
                cast.group(wave).release();
                // Energy continues on the same heading through terrain. Cold
                // blue heads have lost guidance and can no longer harm anyone.
                spent=true;
                if(red) ward.catchBolt(wave,contact,target);
                if(slot<2) boss.sound(next,SoundEvents.AMETHYST_BLOCK_BREAK,1.23f);
            }
            boss.fx().shape(Fx.Kind.HUNTER,pos,next,color(),red && !spent?-age:age);
            if(hit || !boss.arena.flight.contains(next)) {
                boss.fx().shape(Fx.Kind.HUNTER_HIT,pos,next,color(),1);
                if(hit) cast.projectile(target,wave,eclipse?22:18);
                if(!spent) cast.group(wave).release();
                if(hit && slot<2) boss.sound(next,SoundEvents.AMETHYST_BLOCK_BREAK,.72f);
                return false;
            }
            pos=next;
            return true;
        }
    }
}
