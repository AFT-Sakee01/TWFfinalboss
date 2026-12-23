package dev.twf.finalboss.boss;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** The flying mount is wider than most doors. Resolve a straight, swept move
 * because the client interpolates one segment, not three axis-aligned slides. */
final class KnightNavigation {
    private static final Vec3[] BANKS={
            new Vec3(0,1,0),new Vec3(1,0,0),new Vec3(-1,0,0),
            new Vec3(0,0,1),new Vec3(0,0,-1),new Vec3(0,-1,0)};
    private Vec3 turn, beyond, headingFor;
    void reset() { turn=beyond=headingFor=null; }

    private static Vec3 step(Vec3 from,Vec3 to,double speed) {
        Vec3 d=to.subtract(from);
        return d.lengthSqr()<=speed*speed?to:from.add(d.normalize().scale(speed));
    }

    Vec3 move(ApocalypseKnight k,Vec3 goal,double speed,boolean flying) {
        Vec3 from=k.position();
        if(from.equals(goal)) return from;
        if(turn!=null && (headingFor.distanceToSqr(goal)>12*12 || !flying)) turn=null;
        if(turn!=null && turn.distanceToSqr(from)<1e-8) {
            turn=beyond;
            beyond=null;
        }
        Vec3 desired=step(from,goal,speed);
        double bankSpeed=min(min(speed,4.2),max(.55,desired.distanceTo(from)));
        // A turn may have become unnecessary or newly blocked since the last tick.
        if(turn!=null && (from.distanceToSqr(goal)>16*16 || !clear(k,from,goal,false))) {
            Vec3 next=step(from,turn,bankSpeed);
            if(clear(k,from,next,true)) return next;
        }
        turn=null;
        if(clear(k,from,desired,true)) return desired;
        if(flying && detour(k,from,goal)) return step(from,turn,bankSpeed);

        // A grounded charge stops at the obstacle. Never replace a failed move
        // with a teleport to the other side, even when the endpoint is clear.
        Vec3 near=from,far=desired;
        for(int i=0;i<7;i++) {
            Vec3 mid=near.lerp(far,.5);
            if(clear(k,from,mid,false)) near=mid;
            else far=mid;
        }
        return near;
    }

    // Pick the shortest clear bank around the wall. Keep the second waypoint
    // until the entire horse has passed the edge before turning back in.
    private boolean detour(ApocalypseKnight k,Vec3 from,Vec3 goal) {
        Vec3 dir=goal.subtract(from).normalize();
        Vec3 ahead=step(from,goal,12);
        Vec3 escape=null;
        for(int distance:new int[]{2,4,7,11,16,24}) {
            for(Vec3 side:BANKS) {
                if(abs(dir.dot(side))>.85) continue;
                Vec3 offset=side.scale(distance);
                Vec3 bank=from.add(offset),exit=ahead.add(offset);
                if(!k.arena.flight.contains(bank) || !clear(k,from,bank,false)) continue;
                if(escape==null && distance>=7) escape=bank;
                if(!k.arena.flight.contains(exit) || !clear(k,bank,exit,false)) continue;
                turn=bank;
                beyond=exit;
                headingFor=goal;
                return true;
            }
        }
        // A high wall can exceed the local search window. Climb along it,
        // then test the direct line again from the new altitude.
        if(escape==null || from.distanceToSqr(goal)<36) return false;
        turn=escape;
        beyond=null;
        headingFor=goal;
        return true;
    }

    // Split long dashes into short broad-phase queries to avoid scanning a
    // castle-sized cuboid. Only entering a chunk can request it. Testing an
    // alternative route never generates chunks or assumes unloaded space is air.
    static boolean clear(ApocalypseKnight k,Vec3 from,Vec3 to,boolean enter) {
        Vec3 d=to.subtract(from);
        int pieces=max(1,(int)ceil(max(abs(d.x),max(abs(d.y),abs(d.z)))/4));
        Vec3 delta=d.scale(1./pieces);
        AABB body=k.getBoundingBox().move(from.subtract(k.position()));
        double half=body.getXsize()*.5-1e-7, high=body.getYsize()*.5-1e-7;
        for(int i=0;i<pieces;i++,body=body.move(delta)) {
            AABB range=body.expandTowards(delta);
            for(int x=Mth.floor(range.minX)>>4;x<=Mth.floor(range.maxX)>>4;x++)
                for(int z=Mth.floor(range.minZ)>>4;z<=Mth.floor(range.maxZ)>>4;z++) {
                    if(k.world().getChunkForCollisions(x,z)!=null) continue;
                    if(!enter) return false;
                    k.world().getChunk(x,z);
                }
            Vec3 a=body.getCenter(), b=a.add(delta);
            for(var shape:k.world().getBlockCollisions(k,range)) {
                for(var box:shape.toAabbs()) {
                    AABB blocked=box.inflate(half,high,half);
                    if(blocked.contains(a) || blocked.contains(b) || blocked.clip(a,b).isPresent()) return false;
                }
            }
        }
        return true;
    }
}
