package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static java.lang.Math.*;

/** Exercise the same paths as the client, without loading a renderer or placing any blocks. */
@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class CastleBarrageTests {
    private static final double TURN_END=CastleBarrage.OPEN+CastleBarrage.TURN;

    @GameTest(template="arena",batch="knight_casts")
    public static void castleBarrageClearance(GameTestHelper h) {
        for (int radius:new int[]{9,10,15,16,24}) {
            checkCastle(h,radius,7);
            checkCastle(h,radius,107);
        }
        h.succeed();
    }

    private static void checkCastle(GameTestHelper h,int radius,int id) {
        var world=h.getLevel();
        var witness=new FakePlayer(world,new GameProfile(UUID.randomUUID(),"CastleWitness"));
        // Keep the castle and its outer towers above GameTest's barrier shell.
        Vec3 c=h.absoluteVec(new Vec3(10.5,24,10.5));
        witness.setPos(c);
        var arena=new TowerArena(world,c,radius,true);
        // Exercise both the minimum reach and expansion to include a distant, tall roof.
        int near=radius+6, far=radius==9?24:36;
        arena.sites[1]=c.add(-near,4,-near);
        arena.sites[2]=c.add(-far,-3,near+2);
        arena.sites[3]=c.add(far,19,far-1);
        arena.sites[4]=c.add(near,10,-far);
        arena.sites[5]=c.add(0,-7,0);
        if(radius>=16) {
            arena.natural=true;
            arena.sites[1]=c.add(-24,11,-24);
            arena.sites[2]=c.add(-24,11,24);
            arena.sites[3]=c.add(24,11,24);
            arena.sites[4]=c.add(24,21,-24);
            arena.sites[5]=c.add(0,0,20);
        }
        var boss=KnightRegistry.KNIGHT.get().create(world);
        String test="Castle "+id+" r="+radius;
        try {
            boss.prepare(arena,id);
            h.assertTrue(boss.join(witness),test+" admission failed");
            // Let the first pin set the real move, pose, weapon socket and scene. Generate the
            // other two salvos directly so no pin colliders or secondary effects are spawned.
            boss.countdown=0;
            boss.tickCount++;
            boss.tick();
            Fx.Scene scene=null;
            Vec3 previous=null;
            for (int wave=0;wave<3;wave++) {
                if (wave>0) {
                    boss.tickCount+=32;
                    CastleBarrage.send(boss,boss.origin(),wave,id==107);
                }
                String where=test+" wave="+wave;
                var frame=Fx.take(witness);
                if (wave==0) {
                    scene=frame.scene();
                    h.assertTrue(scene!=null && scene.sites().equals(List.of(arena.sites))
                            && scene.radius()==radius,where+" wrong tower layout");
                    h.assertTrue(frame.paths().stream().anyMatch(p->p.kind()==Fx.Cue.PIN
                            && p.from().distanceToSqr(boss.origin())<1e-8),where+" missing real pin");
                }
                var paths=frame.paths().stream().filter(p->p.kind()==Fx.Cue.SWEEP
                        || p.kind()==Fx.Cue.THUNDER_SWEEP).toList();
                h.assertTrue(paths.size()==1,where+" expected one authoritative direction");
                var path=paths.get(0);
                h.assertTrue(path.kind()==(id==107?Fx.Cue.THUNDER_SWEEP:Fx.Cue.SWEEP)
                        && path.duration()==CastleBarrage.LIFE && path.from().distanceToSqr(boss.origin())<1e-8,
                        where+" wrong variant or detached from live weapon");
                h.assertTrue(previous==null || path.to().distanceToSqr(previous)>1,where+" repeated bearing");
                previous=path.to();
                checkGeometry(h,scene,CastleBarrage.plan(scene,path),id,where);
            }
        } finally {
            boss.discard();
            Fx.take(witness);
        }
    }

    private static void checkGeometry(GameTestHelper h,Fx.Scene scene,CastleBarrage.Plan plan,int id,String where) {
        AABB[] decks=new AABB[scene.sites().size()];
        for (int i=0;i<decks.length;i++) {
            Vec3 p=scene.sites().get(i);
            double r=scene.radius(i)+1.5;
            decks[i]=new AABB(p.x-r,p.y-1,p.z-r,p.x+r,p.y+6.5,p.z+r).inflate(.001);
        }
        h.assertTrue(plan.arms()==(id==107?4:3) && TURN_END+7<=plan.cue().duration(),
                where+" incomplete crown or clipped afterimage");
        int[] shots=new int[plan.arms()];
        for (int arm=0;arm<plan.arms();arm++) {
            Vec3 prev=plan.rail(arm,0);
            h.assertTrue(prev.distanceToSqr(plan.cue().from())<1e-8,where+" rail detached from muzzle");
            h.assertTrue(plan.rail(arm,CastleBarrage.OPEN).distanceTo(plan.rail(arm,TURN_END))>10,
                    where+" static firing node");
            for (int step=1;step<=TURN_END*8;step++) {
                Vec3 p=plan.rail(arm,step/8.);
                clear(h,decks,prev,p,where,arm);
                prev=p;
            }
        }
        double farthest=0;
        int index=0;
        for (var lance:plan.lances()) {
            h.assertTrue(lance.fired()>=CastleBarrage.OPEN && lance.fired()<=TURN_END
                    && lance.travel()>0 && lance.fired()+lance.travel()+8<=plan.cue().duration(),
                    where+" invalid launch or clipped final burst "+index);
            int owner=-1;
            for (int arm=0;arm<plan.arms();arm++)
                if (plan.rail(arm,lance.fired()).distanceToSqr(lance.root())<1e-8) owner=arm;
            h.assertTrue(owner>=0,where+" shot detached from rotating node "+index);
            shots[owner]++;
            Vec3 prev=lance.point(0);
            h.assertTrue(prev.distanceToSqr(lance.root())<1e-8,where+" discontinuous launch "+index);
            for (int step=1;step<=128;step++) {
                Vec3 p=lance.point(step/128.);
                clear(h,decks,prev,p,where,index);
                prev=p;
            }
            h.assertTrue(prev.distanceToSqr(lance.end())<1e-8,where+" missed endpoint "+index);
            farthest=max(farthest,prev.subtract(scene.sites().get(0)).horizontalDistance());
            // The three sparks in CastleRain drift for eight ticks beyond the endpoint.
            Vec3 forward=lance.end().subtract(lance.root()).multiply(1,0,1).normalize();
            Vec3 side=new Vec3(-forward.z,0,forward.x);
            double scale=lance.large()?1.46:1;
            for (int branch=-1;branch<=1;branch++) for (int step=0;step<=32;step++) {
                double u=step/32.;
                Vec3 tip=prev.add(side.scale(branch*scale*1.55*sqrt(u))).add(forward.scale(2.7*u))
                        .add(0,scale*(branch==0?6.7:3.9)*sin(PI*u*.85),0);
                clear(h,decks,prev.lerp(tip,u),tip,where,index);
            }
            index++;
        }
        for (int count:shots) h.assertTrue(count>=2,where+" inactive firing node");
        h.assertTrue(farthest>=50,where+" did not reach the outer castle");
    }

    private static void clear(GameTestHelper h,AABB[] decks,Vec3 a,Vec3 b,String where,int index) {
        if (!Double.isFinite(b.lengthSqr())) h.fail(where+" non-finite sample "+index);
        for (int i=0;i<decks.length;i++) {
            AABB box=decks[i];
            if (max(a.y,b.y)<box.minY || min(a.y,b.y)>box.maxY
                    || max(a.x,b.x)<box.minX || min(a.x,b.x)>box.maxX
                    || max(a.z,b.z)<box.minZ || min(a.z,b.z)>box.maxZ) continue;
            if (box.contains(a) || box.contains(b) || box.clip(a,b).isPresent())
                h.fail(where+" path "+index+" entered tower "+i+" between "+a+" and "+b);
        }
    }
}
