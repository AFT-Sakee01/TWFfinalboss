package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class KnightRiteTests {
    private static final class Fight implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight boss;
        final EncounterTests.Pilot pilot;
        final Vec3 roof;
        double error;

        Fight(GameTestHelper h,boolean demo) {
            this.h=h;
            roof=h.absoluteVec(new Vec3(10.5,126,10.5));
            pilot=new EncounterTests.Pilot(h);
            pilot.setPos(roof.add(5,0,7));
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(new TowerArena(h.getLevel(),roof,10,false),0);
            if(demo) {
                boss.countdown=0;
                boss.range=new RangeSession(boss,pilot);
                h.assertTrue(boss.range.startDemo(pilot)==1,"Demo failed to start");
            }
            h.assertTrue(boss.join(pilot),"Missing pilot");
        }

        Fx.Frame tick() {
            boss.tickCount++;
            boss.tick();
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                Fx.take(pilot).write(buf);
                return Fx.Frame.read(buf);
            } finally { buf.release(); }
        }

        Fx.Frame check(int phase,int age) {
            var frame=tick();
            var shapes=frame.shapes().stream().filter(s->s.kind()==Fx.Kind.RITE).toList();
            String key="phase "+phase+" frame "+age;
            h.assertTrue(boss.ritual()==phase && shapes.size()==(phase==0?0:1),"Unexpected action in "+key);
            if(phase!=0) {
                var s=shapes.get(0);
                h.assertTrue(boss.cast==null && boss.ritualAge(boss.tickCount)==age
                        && s.width()==age && s.color()==(boss.getId()<<3|phase),"Bad clock or owner in "+key);
                h.assertTrue(s.a().distanceToSqr(boss.position())<1e-8,"Detached mount in "+key);
                double delta=renderedSocket(phase,age,boss).distanceTo(s.b());
                h.assertTrue(delta<.004,"Detached shield/lance in "+key+" by "+delta);
                error=Math.max(error,delta);
            }
            return frame;
        }

        @Override public void close() { boss.discard(); Fx.take(pilot); }
    }

    // Recreate the model's matrix stack independently, without loading any
    // client classes or calling the server's socket/point/world helpers.
    private static Vec3 renderedSocket(int phase,int age,ApocalypseKnight k) {
        var pose=RitualPose.at(phase,age);
        var rig=pose.rig();
        Matrix4f model=new Matrix4f().rotateY((float)Math.toRadians(-k.getYRot()-90))
                .translate(0,(float)(WeaponPose.PIVOT+rig.seat()),0)
                .rotateX(rig.bank()).rotateZ(rig.pitch()).translate(0,-(float)WeaponPose.PIVOT,0)
                .translate(-.2f,1.66f,0).rotateY(rig.sweep()).rotateZ(rig.body());
        Vec3 grip=phase==2?pose.reins():rig.hand();
        model.translate((float)grip.x,(float)grip.y,(float)grip.z);
        Vector3f local;
        if(phase==2) {
            float lift=(float)pose.guard();
            local=new Vector3f(-.07f+.17f*lift,.016f+.15f*lift,.234f-.14f*lift);
        } else {
            model.rotateY(rig.yaw()).rotateZ(rig.tilt());
            local=new Vector3f(4.12f,0,0);
        }
        var p=model.transformPosition(local);
        return k.position().add(p.x,p.y,p.z);
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void mountedArrivalAndTakeoff(GameTestHelper h) {
        for(boolean demo:new boolean[]{false,true}) try(var f=new Fight(h,demo)) {
            var k=f.boss;
            if(!demo) {
                k.assemble(200);
                for(int t=0;t<100;t++) {
                    f.check(0,t);
                    h.assertTrue(k.waitingInRift(),"Appeared before the rift opened");
                }
            }
            for(int t=0;t<76;t++) {
                var frame=f.check(1,t);
                h.assertTrue(k.position().distanceToSqr(KnightRite.entry(f.roof,t))<1e-8
                        && k.flying()==(t<48),"Bad arrival path at "+t);
                if(t==0) h.assertTrue(!k.waitingInRift() && k.position().distanceToSqr(f.roof.add(0,16,-12))<1e-8,"Missing high entry");
                if(t>=48) h.assertTrue(k.position().distanceToSqr(f.roof.add(0,0,-3))<1e-8,"Missing roof landing");
                var hits=frame.paths().stream().filter(p->p.kind()==Fx.Cue.CRASH).toList();
                h.assertTrue(hits.size()==(t==48?1:0) && (t!=48 || hits.get(0).to().distanceToSqr(k.position())<1e-8),
                        "Landing impact not aligned at "+t);
            }
            for(int t=76;t<100;t++) {
                f.check(0,t);
                h.assertTrue(k.cast==null,"Opener cut into the runway");
            }
            f.check(0,100);
            h.assertTrue(k.cast instanceof PatternCast && k.cast.id==1 && k.cast.t==1,
                    "Opening attack skipped after mounted arrival");
            System.out.println("Knight rite arrival demo="+demo+" landing=48 runway=24 max socket error="+f.error);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void phaseRitesPreserveOpeners(GameTestHelper h) {
        try(var f=new Fight(h,false)) {
            var k=f.boss;
            k.countdown=0;
            int echo=-1;
            for(int next=2;next<=5;next++) {
                k.resetTarget();
                k.setHealth(k.getMaxHealth()*Rotation.threshold(next-1));
                for(int age=0;age<40;age++) {
                    f.check(next,age);
                    h.assertTrue(!EchoCast.busy(h.getLevel()),"Reserved an echo during a salute");
                    if(next>=4) h.assertTrue(k.flying() && k.motion()==(next==4?605:705),"Missing wing pose");
                }
                Vec3 perch=next<4?f.roof.add(0,9,0):f.roof.add(0,next==4?12:16,-9);
                h.assertTrue(k.position().distanceToSqr(perch)<1e-8,"Missed perch in phase "+next);
                f.check(0,40);
                h.assertTrue(k.rotation.phase==next && k.cast!=null && k.cast.t==1,"Missing opener in phase "+next);
                if(next<4) {
                    h.assertTrue(k.cast instanceof EchoCast && k.cast.id!=echo && EchoCast.busy(h.getLevel()),
                            "Missing or repeated realm echo");
                    echo=k.cast.id;
                } else h.assertTrue(k.cast instanceof AerialCast && k.cast.id==(next==4?601:701),
                        "Flight opener lost in phase "+next);
            }
            System.out.println("Knight rite 4 transitions of 40 ticks, distinct echoes and 601/701, max socket error="+f.error);
        }
        h.succeed();
    }
}
