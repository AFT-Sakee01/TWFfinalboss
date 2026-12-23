package dev.twf.finalboss.boss;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Continuous airspace across the entire generated castle, independent of the rooftop fight. */
final class TowerFlight {
    private static final String SAVED="twffinalboss:flight";
    private final TowerArena arena;
    private final Map<UUID,Vec3> lastInside=new HashMap<>();
    private AABB castle;

    TowerFlight(TowerArena arena) { this.arena=arena; }

    // Only read structure metadata. AABB.of includes the outer face of the last block.
    void include(BoundingBox piece) {
        var bounds=AABB.of(piece);
        castle=castle==null?bounds:castle.minmax(bounds);
    }

    // Structures can extend much farther in one direction than the other. Use six
    // independent planes and leave room to bank outside the walls or above the spires.
    // A temporary arena has no structure start. Give it a castle-sized practice area.
    double minX() {
        return Math.max(arena.level.getWorldBorder().getMinX()+.5,
                castle==null?arena.sites[0].x-144:castle.minX-24);
    }
    double maxX() {
        return Math.min(arena.level.getWorldBorder().getMaxX()-.5,
                castle==null?arena.sites[0].x+144:castle.maxX+24);
    }
    double minZ() {
        return Math.max(arena.level.getWorldBorder().getMinZ()+.5,
                castle==null?arena.sites[0].z-144:castle.minZ-24);
    }
    double maxZ() {
        return Math.min(arena.level.getWorldBorder().getMaxZ()-.5,
                castle==null?arena.sites[0].z+144:castle.maxZ+24);
    }
    double minY() {
        return Math.max(arena.level.getMinBuildHeight(),castle==null?arena.sites[0].y-104:castle.minY-8);
    }
    double maxY() {
        return Math.min(arena.level.getMaxBuildHeight()-2,castle==null?arena.sites[0].y+80:castle.maxY+48);
    }
    AABB bounds() { return new AABB(minX(),minY(),minZ(),maxX(),maxY(),maxZ()); }
    boolean contains(Vec3 pos) { return contains(pos,0); }
    boolean contains(Vec3 pos,double padding) {
        return pos.x>=minX()-padding && pos.x<=maxX()+padding
                && pos.z>=minZ()-padding && pos.z<=maxZ()+padding
                && pos.y>=minY()-padding && pos.y<=maxY()+padding;
    }
    private static double clamp(double value,double low,double high,double margin) {
        double inset=Math.min(margin,(high-low)*.5);
        return Mth.clamp(value,low+inset,high-inset);
    }
    Vec3 clamp(Vec3 pos,double margin) {
        return new Vec3(clamp(pos.x,minX(),maxX(),margin),clamp(pos.y,minY(),maxY(),margin),
                clamp(pos.z,minZ(),maxZ(),margin));
    }

    // Vanilla persists mayfly and flying. Store their originals in the same player save
    // so a crash cannot turn a temporary grant into permanent survival flight.
    void start(ServerPlayer p) {
        grant(p,true);
    }
    void observe(ServerPlayer p) {
        if(!p.getAbilities().mayfly) grant(p,false);
        if(p.getPersistentData().contains(SAVED)) guard(p);
    }
    private void grant(ServerPlayer p,boolean launch) {
        if(!p.isAlive() || p.isRemoved() || p.isCreative() || p.isSpectator()) return;
        var data=p.getPersistentData();
        var abilities=p.getAbilities();
        if(!data.contains(SAVED)) {
            var tag=new CompoundTag();
            tag.putBoolean("mayfly",abilities.mayfly);
            tag.putBoolean("flying",abilities.flying);
            // A bare summon has no return-home record. Remember the takeoff point.
            if(!arena.managed) {
                tag.putString("dimension",arena.level.dimension().location().toString());
                tag.putDouble("x",p.getX());
                tag.putDouble("y",p.getY());
                tag.putDouble("z",p.getZ());
            }
            data.put(SAVED,tag);
        } else if(abilities.mayfly) return;

        // Ground contact cancels vanilla flight. Lift the player before the ability
        // packet, but preserve both view angles and the player's own flying speed.
        if(launch && !abilities.flying && (p.onGround() || p.getY()<=arena.sites[0].y+.1)) {
            var lift=p.position().add(0,1.25,0);
            if(contains(lift) && clear(p,lift)) TowerArena.relocate(p,lift);
        }
        p.fallDistance=0;
        abilities.mayfly=true;
        if(launch) abilities.flying=true;
        p.onUpdateAbilities();
    }

    private static boolean clear(ServerPlayer p,Vec3 pos) {
        var box=p.getBoundingBox().move(pos.subtract(p.position()));
        var chunks=p.serverLevel().getChunkSource();
        // Never generate a remote chunk just to test a possible correction.
        for(int x=Mth.floor(box.minX)>>4;x<=Mth.floor(box.maxX)>>4;x++)
            for(int z=Mth.floor(box.minZ)>>4;z<=Mth.floor(box.maxZ)>>4;z++)
                if(!chunks.hasChunk(x,z)) return false;
        return p.level().noCollision(p,box) && !p.level().containsAnyLiquid(box);
    }

    private Vec3 correction(ServerPlayer p) {
        Vec3 edge=clamp(p.position(),1.5);
        if(clear(p,edge)) return edge;
        // The closest point can be inside a wall, bridge or mountain. Stay near
        // that face when possible, then try the player's last valid location.
        for(int distance=1;distance<=6;distance++) for(var axis:Direction.values()) {
            Vec3 candidate=edge.relative(axis,distance);
            if(contains(candidate) && clear(p,candidate)) return candidate;
        }
        var previous=lastInside.get(p.getUUID());
        if(previous!=null && contains(previous) && clear(p,previous)) return previous;
        return arena.sites[0].add(0,1.25,0);
    }

    void guard(ServerPlayer p) {
        if(!p.getAbilities().mayfly) start(p);
        p.fallDistance=0;
        if(contains(p.position())) {
            lastInside.put(p.getUUID(),p.position());
            return;
        }
        boolean below=p.getY()<minY();
        TowerArena.relocate(p,correction(p));
        // A player can toggle flight off to land. Catch a fall below the castle.
        if(below && p.getAbilities().mayfly && !p.getAbilities().flying && !p.isCreative()) {
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
        }
    }

    boolean stop(ServerPlayer p) {
        lastInside.remove(p.getUUID());
        // Leaving a managed arena already returns the player home. Ending an
        // airborne drill in place needs its own safe landing before the next tick.
        boolean land=restore(p);
        if(land && arena.managed && TowerEvents.inFight(p) && p.level()==arena.level)
            TowerArena.relocate(p,arena.sites[0]);
        return land;
    }

    static boolean restore(ServerPlayer p) {
        var data=p.getPersistentData();
        if(!data.contains(SAVED)) return false;
        var tag=data.getCompound(SAVED);
        data.remove(SAVED);
        if(p.isCreative() || p.isSpectator()) return false;
        var abilities=p.getAbilities();
        abilities.mayfly=tag.getBoolean("mayfly");
        abilities.flying=tag.getBoolean("flying");
        p.fallDistance=0;
        if(p.isRemoved()) return false;
        p.onUpdateAbilities();
        if(!p.isAlive() || abilities.flying) return false;
        var origin=TowerArena.returnPoint(p,tag);
        if(origin!=null) TowerArena.relocate(p,origin);
        return true;
    }
}
