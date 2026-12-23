package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class OrbitTests {
    private static final int[] MOVES={7,107,14,302,304,305};

    @GameTest(template="arena",batch="castle_range")
    public static void knightOrbitClearance(GameTestHelper h) {
        h.assertTrue(KnightOrbit.direction(5)==0,"Ground sweep must stay on the platform");
        double halfWidth=KnightRegistry.KNIGHT.get().getWidth()*.5;
        for (int move:MOVES) for (int radius=9;radius<=24;radius++) {
            String where="Orbit "+move+" radius "+radius;
            int sign=switch (move) {
                case 7,14,304 -> 1;
                default -> -1;
            };
            int period=KnightOrbit.period(move,radius);
            if(radius==24) {
                int expected=switch(move) { case 7,107 -> 56; case 302 -> 75; case 304 -> 62; case 305 -> 90; default -> 73; };
                h.assertTrue(period==expected && Math.abs(KnightOrbit.offset(move,radius,0).z)>24.5,where+" did not reach outer merlon");
            }
            Vec3 start=KnightOrbit.offset(move,radius,0), prev=start;
            double turn=0, low=start.y, high=start.y;
            // The rider's center clears even the .12 lip. The entire collision box must
            // clear the bell tower, whose first wall blocks are at offsets (+18,-18).
            for (int i=1;i<=4*period;i++) {
                Vec3 at=KnightOrbit.offset(move,radius,i*.25);
                double dx=Math.abs(at.x), dz=Math.abs(at.z);
                h.assertTrue(Math.max(dx,dz)>Math.min(radius,16)+.12 && Math.min(dx,dz)+halfWidth<17.5,
                        where+" crossed a roof at quarter tick "+i);
                double step=Math.atan2(prev.x*at.z-prev.z*at.x,prev.x*at.x+prev.z*at.z);
                h.assertTrue(step*sign>0 && prev.distanceTo(at)<1,where+" reversed or jumped at "+i);
                turn+=step;
                low=Math.min(low,at.y);
                high=Math.max(high,at.y);
                prev=at;
            }
            h.assertTrue(Math.abs(turn-sign*2*Math.PI)<1e-6 && start.distanceToSqr(prev)<1e-8,
                    where+" failed to complete one circuit");
            h.assertTrue(low>5 && high-low>5,where+" missing altitude changes");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void knightOrbitLaunches(GameTestHelper h) {
        var wire=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int move:MOVES) {
                checkCast(h,wire,move,9);
                checkCast(h,wire,move,16);
                checkCast(h,wire,move,24);
            }
        } finally {
            wire.release();
        }
        h.succeed();
    }

    private static void checkCast(GameTestHelper h,FriendlyByteBuf wire,int move,int radius) {
        var level=h.getLevel();
        var viewer=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"OrbitViewer"));
        // 1.21 encloses the 24x6x24 template in barriers. The widest orbit
        // crosses the side walls, so it needs a clear aerial test volume.
        Vec3 c=h.absoluteVec(new Vec3(10.5,24,10.5));
        viewer.setPos(c);
        viewer.setOnGround(true);
        var boss=KnightRegistry.KNIGHT.get().create(level);
        String key="Orbit "+move+" radius "+radius;
        try {
            boss.prepare(new TowerArena(level,c,radius,true),move);
            h.assertTrue(boss.join(viewer),key+" admission");
            boss.countdown=0;
            int shots=0, t=0;
            Vec3 rebound=null;
            for (;t<240;t++) {
                viewer.setPos(c.add(4*Math.sin(t*.05),0,4*Math.cos(t*.05)));
                boss.tickCount++;
                boss.tick();
                var frame=Fx.take(viewer);
                if (boss.cast==null) break; // Recovery already moved the knight back to the platform.
                String where=key+" tick "+t;
                h.assertTrue(boss.motion()==move && boss.flying()
                                && boss.position().distanceToSqr(c.add(KnightOrbit.offset(move,radius,t)))<1e-8,
                        where+" wrong airborne pose");
                for (var path:frame.paths()) {
                    boolean attack=switch (move) {
                        case 7,107 -> path.kind()==Fx.Cue.PIN;
                        case 14,302 -> path.kind()==Fx.Cue.BOLT;
                        case 304 -> path.kind()==Fx.Cue.BOUNCE;
                        case 305 -> path.kind()==Fx.Cue.ARC || path.kind()==Fx.Cue.BOLT;
                        default -> false;
                    };
                    if (!attack) continue;
                    Vec3 from=move==304 && shots%3!=0 ? rebound : boss.origin();
                    h.assertTrue(path.from().distanceToSqr(from)<1e-8,where+" stale launch point");
                    if (move==304) {
                        h.assertTrue(t==5+shots*16 && path.duration()==10,where+" changed ricochet beat");
                        rebound=path.to();
                    }
                    if (move==14) h.assertTrue(t==0 && path.duration()==4 && path.to().equals(c),
                            where+" clock seed did not reach the hub");
                    if (move==305) h.assertTrue(t==shots*6 && path.to().equals(c.add(0,1.3,0))
                                    && path.duration()==10 && t+path.duration()==RangedCast.starLaunch(2*shots)
                                    && path.kind()==(shots==0?Fx.Cue.ARC:Fx.Cue.BOLT),
                            where+" spiral charge out of sync");
                    shots++;
                }
                if (move==14) checkClock(h,wire,frame,c,radius,t,where);
            }
            int expected=switch (move) {
                case 7,107 -> 3;
                case 14 -> 1;
                case 302 -> 1;
                case 304 -> 6;
                case 305 -> 19;
                default -> throw new IllegalArgumentException();
            };
            h.assertTrue(shots==expected,key+" launch count "+shots);
            h.assertTrue(boss.cast==null && t>=KnightOrbit.period(move,radius),key+" incomplete flight");
            if (move==14) h.assertTrue(t==9+PatternGeometry.clockSweep(radius),key+" wrong sweep length");
        } finally {
            boss.discard();
            Fx.take(viewer);
        }
    }

    private static void checkClock(GameTestHelper h,FriendlyByteBuf wire,Fx.Frame frame,Vec3 center,
                                   int radius,int tick,String where) {
        // The high byte carries the authoritative time of the animated blade.
        wire.clear();
        frame.write(wire);
        int samples=0;
        for (var shape:Fx.Frame.read(wire).shapes()) if (shape.kind()==Fx.Kind.CLOCK) {
            h.assertTrue(shape.a().distanceToSqr(center)<1e-8 && shape.width()==radius
                            && (shape.color()>>>24)==tick && (shape.color()&0xffffff)==0xffbc39,
                    where+" clock radius, pivot, time or gold tint corrupted");
            samples++;
        }
        h.assertTrue(samples==(tick>=4 && tick%2==0 ? 1 : 0),where+" missing or duplicate clock sample");
    }
}
