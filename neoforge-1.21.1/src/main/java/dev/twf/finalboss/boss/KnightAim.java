package dev.twf.finalboss.boss;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Server-side ground tracks. Only the final, immutable firing solution goes to the renderer. */
final class KnightAim {
    private final ApocalypseKnight boss;
    private int turn;
    private final Map<UUID,Track> tracks=new HashMap<>();
    private static final class Track {
        Vec3 feet, speed=Vec3.ZERO;
        int samples, tick;
        void observe(Vec3 pos,int now) {
            Vec3 step=feet==null?Vec3.ZERO:pos.subtract(feet).multiply(1,0,1);
            if(feet==null || now!=tick+1 || step.lengthSqr()>.81 || Math.abs(pos.y-feet.y)>2) {
                speed=Vec3.ZERO;
                samples=0;
            } else {
                if(step.lengthSqr()>.28*.28) step=step.normalize().scale(.28);
                if(step.dot(speed)<0 || step.lengthSqr()<.0001) speed=Vec3.ZERO;
                speed=speed.lerp(step,.58);
                samples++;
            }
            tick=now;
            feet=pos;
        }
    }

    KnightAim(ApocalypseKnight boss) { this.boss=boss; }

    void reset() { turn=0; tracks.clear(); }
    void next() { turn=(turn+1)%boss.targets().size(); }
    ServerPlayer primary(List<ServerPlayer> roster) {
        // Co-op scripts assign fixed roles. In ordinary multiplayer the party itself rotates.
        int first=boss.showing() && boss.range.program.preview()>=0?turn%roster.size():0;
        return roster.get(first);
    }
    private boolean eligible(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && p.level()==boss.level() && boss.siteOf(p)==0;
    }

    void observe() {
        int now=boss.tickCount;
        for(var p:boss.targets()) if(eligible(p))
            tracks.computeIfAbsent(p.getUUID(),id->new Track()).observe(p.position(),now);
        tracks.values().removeIf(track->track.tick!=now);
    }
    List<ServerPlayer> order() {
        var roster=boss.targets();
        var ordered=new ArrayList<ServerPlayer>(roster.size());
        int first=roster.indexOf(primary(roster));
        for(int n=0;n<roster.size();n++) {
            var p=roster.get((first+n)%roster.size());
            if(eligible(p)) ordered.add(p);
        }
        return ordered;
    }
    void mark(ServerPlayer target,int ticks) {
        if(!boss.showing()) return;
        if(boss.rapid()) ticks=(int)Math.ceil(ticks/AerialCast.rate(boss.motion()));
        boss.range.program.mark(target,ticks);
    }
    Vec3 predict(ServerPlayer p,int ahead,double margin) {
        Vec3 v=p.position();
        var track=tracks.get(p.getUUID());
        if(track!=null && track.samples>=3 && track.tick==boss.tickCount)
            v=v.add(track.speed.scale(Math.min(8,ahead)));
        return boss.arena.nearestDeck(boss.clamp(v,margin));
    }
    Vec3 lock(int offset,int ahead,double margin,int ticks) {
        var order=order();
        if(order.isEmpty()) return boss.center();
        var p=order.get(offset%order.size());
        mark(p,ticks);
        return predict(p,ahead,margin);
    }
}
