package dev.twf.finalboss.boss;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Keep a moving pocket ticking, even when two players split up across the castle.
 * Never force-load the hundreds of chunks inside the structure bounding box. */
final class CastlePursuit {
    private static final TicketType<UUID> RIDER=TicketType.create("twffinalboss_rider",UUID::compareTo,80);
    private ChunkPos tracked;
    private int sampled=-1, lastAdvance;
    private UUID pilot;
    private double shortest;
    boolean tracking() { return tracked!=null; }

    void follow(ApocalypseKnight k,Vec3 pos,boolean airborne) {
        if(!airborne) { clear(k.world(),k.getUUID()); return; }
        var next=new ChunkPos(BlockPos.containing(pos));
        boolean moved=!next.equals(tracked);
        if(!moved && k.tickCount%20!=0) return;
        k.world().getChunkSource().addRegionTicket(RIDER,next,4,k.getUUID());
        if(moved) clear(k.world(),k.getUUID());
        tracked=next;
    }
    void clear(ServerLevel level,UUID owner) {
        if(tracked!=null) level.getChunkSource().removeRegionTicket(RIDER,tracked,4,owner);
        tracked=null;
    }
    private Vec3 waypoint(ApocalypseKnight k,Vec3 target) {
        Vec3 goal=target;
        if(k.arena.natural && target.subtract(k.position()).horizontalDistanceSqr()>36*36) {
            // Fly over the intervening spires. Descend near the pilot rather
            // than diving into the roof or hillside at the start of the trip.
            double cruise=Math.min(k.arena.flight.maxY()-4,k.center().y+54);
            double y=Math.max(target.y,cruise);
            goal=k.getY()<y-10?k.position().add(0,y-k.getY(),0):new Vec3(target.x,y,target.z);
        }
        return k.arena.flight.clamp(goal,0);
    }
    // A sealed room or a passage narrower than the horse must not freeze
    // the rotation. Count 80 ticks without progress, not 80 ticks in flight.
    boolean needsApproach(ApocalypseKnight k) {
        var target=k.focus();
        Vec3 feet=target.position();
        if(k.position().distanceToSqr(feet)<=36*36) {
            pilot=null;
            return false;
        }
        Vec3 via=waypoint(k,feet);
        double remaining=k.position().subtract(feet).horizontalDistance()
                +Math.abs(k.getY()-via.y)+Math.abs(via.y-feet.y);
        if(!target.getUUID().equals(pilot) || k.tickCount-sampled>1 || remaining<shortest-.5) {
            lastAdvance=k.tickCount;
            shortest=remaining;
            pilot=target.getUUID();
        }
        sampled=k.tickCount;
        return sampled-lastAdvance<80;
    }
    void closeIn(ApocalypseKnight k,Vec3 target) {
        k.pose(waypoint(k,target),target,true,4.2);
    }
}
