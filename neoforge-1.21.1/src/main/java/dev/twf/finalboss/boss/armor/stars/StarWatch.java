package dev.twf.finalboss.boss.armor.stars;

import dev.twf.finalboss.boss.armor.ArmorSignal;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shared between the original collision visitors and the end-of-tick vanilla pass. */
public final class StarWatch {
    public static final int HORIZON=12;
    public static final double MARGIN=StarSweep.MARGIN;
    final ServerPlayer player;
    final StarLedger ledger=new StarLedger();
    final Map<Entity,StarLedger.Pass> arrows=new WeakHashMap<>();
    boolean helmet, pair;
    long now;
    final StarWarning warning=new StarWarning();

    StarWatch(ServerPlayer player) { this.player=player; }
    public boolean listening() { return helmet; }

    public void hit(StarVolley group) {
        if(pair) ledger.sample(group,0,StarSweep.HIT,now);
    }

    public void sphere(StarVolley group,int id,Vec3 from,Vec3 to,Vec3 a,Vec3 b,double r) {
        if(pair) ledger.sample(group,id,StarSweep.sphere(from,to,a,b,r,false),now);
    }

    public void flat(StarVolley group,int id,Vec3 a,Vec3 b,double r,double remaining) {
        Vec3 target=player.position();
        if(pair) ledger.sample(group,id,StarSweep.sphere(target,target,a,b,r,true),now);
        if(helmet && remaining>0) {
            Vec3 v=b.subtract(a);
            double eta=StarSweep.eta(b,v,target,r,Math.min(HORIZON,remaining),true);
            if(eta>0) incoming(b,v,eta);
        }
    }

    /** Project a moving spear rack onto the nearest occupied lane, keeping the exact
     * half-block front used by the deck collision (no added height check). */
    public void rack(StarVolley group,int id,Vec3 a,Vec3 b,double remaining) {
        if(group==null) return;
        boolean x=Math.abs(b.x-a.x)>Math.abs(b.z-a.z);
        Vec3 at=player.position();
        double dx=x?.5:0,dz=x?0:.5;
        AABB target=new AABB(at.x-dx,a.y-1,at.z-dz,at.x+dx,a.y+1,at.z+dz);
        box(group,id,target,a,b);
        if(helmet && remaining>0 && Math.abs(x?at.z-b.z:at.x-b.x)<1e-7) {
            double speed=b.distanceTo(a);
            double eta=((x?at.x-b.x:at.z-b.z)*Math.signum(x?b.x-a.x:b.z-a.z)-.5)/speed;
            if(eta<=remaining) incoming(b.add(0,1,0),b.subtract(a),eta);
        }
    }

    public void box(StarVolley group,int id,AABB box,Vec3 a,Vec3 b) {
        if(pair) ledger.sample(group,id,StarSweep.box(box,a,b),now);
    }

    public void line(Vec3 position,Vec3 v,Vec3 target,double r,double remaining,Entity clipper) {
        if(!helmet || remaining<=0) return;
        double eta=StarSweep.eta(position,v,target,r,Math.min(HORIZON,remaining),false);
        if(eta>0 && (clipper==null || clear(clipper,position,position.add(v.scale(eta)))))
            incoming(position,v,eta);
    }

    public void single(Entity shot,AABB box,Vec3 a,Vec3 b) {
        if(!pair) return;
        int phase=StarSweep.box(box,a,b);
        if(phase==0) return;
        var pass=arrows.computeIfAbsent(shot,key->new StarLedger.Pass());
        boolean crossed=pass.eligible();
        pass.record(0,phase,now);
        ledger.combat(now);
        if(!crossed && pass.eligible() && clear(shot,a,b) && ledger.gain(now)) sync(true);
    }

    public void straightBox(AABB box,Vec3 position,Vec3 v,double remaining,Entity clipper) {
        if(!helmet || remaining<=0) return;
        Vec3 end=position.add(v.scale(Math.min(HORIZON,remaining)));
        Vec3 contact=box.clip(position,end).orElse(null);
        if(contact==null || clipper!=null && !clear(clipper,position,contact)) return;
        incoming(position,v,contact.distanceTo(position)/v.length());
    }

    // Only terrain-clipped projectiles use this. Scripted rays obey their own field bounds.
    static boolean clear(Entity source,Vec3 from,Vec3 to) {
        var level=source.level();
        AABB path=new AABB(from,to);
        if(!level.hasChunksAt(BlockPos.containing(path.minX,path.minY,path.minZ),
                BlockPos.containing(path.maxX,path.maxY,path.maxZ))) return false;
        return level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,source)).getType()==HitResult.Type.MISS;
    }

    public void incoming(Vec3 point,Vec3 v,double eta) {
        if(helmet) warning.offer(point,v,eta,player.getEyePosition(),player.getLookAngle(),player.getYRot());
    }

    void flush() {
        warning.flush(now,helmet,(at,v,eta,life)->ArmorSignal.self(player,"warn",at,v,eta,life));
    }

    void sync(boolean pickup) {
        ArmorSignal.emit(player,"stars",player.position(),Vec3.ZERO,ledger.count(),pickup?1:0);
    }
    void reset() {
        boolean had=ledger.count()>0;
        ledger.clear();
        arrows.clear();
        if(had) sync(false);
    }
}
