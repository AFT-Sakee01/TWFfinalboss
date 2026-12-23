package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.EncounterTests.expectedDamage;

import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class MultiAimTests {
    private static final class Runner extends FakePlayer {
        float loss;
        Runner(GameTestHelper h,Vec3 c,int i) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),"Runner"+i));
            setPos(c);
            setOnGround(true);
        }
        @Override public boolean hurt(DamageSource hit,float amount) {
            loss+=amount;
            return true;
        }
    }
    private static final class Fight implements AutoCloseable {
        final Vec3 c;
        final Runner[] party=new Runner[4];
        final ApocalypseKnight k;
        Fight(GameTestHelper h) {
            c=h.absoluteVec(new Vec3(12.5,40,12.5));
            k=KnightRegistry.KNIGHT.get().create(h.getLevel());
            k.prepare(new TowerArena(h.getLevel(),c,24,true),302);
            for(int i=0;i<4;i++) {
                party[i]=new Runner(h,c,i);
                h.assertTrue(k.join(party[i]),"Four-player join failed");
            }
            k.countdown=0;
        }
        Fx.Frame step() {
            k.tickCount++;
            k.tick();
            for(int i=1;i<4;i++) Fx.take(party[i]);
            return Fx.take(party[0]);
        }
        @Override public void close() {
            k.discard();
            for(var p:party) Fx.take(p);
        }
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void fourSeparateBearings(GameTestHelper h) {
        try(var f=new Fight(h)) {
            Vec3[] fixed=new Vec3[4], sockets=new Vec3[4];
            int origins=0, shots=0;
            for(int t=0;t<=78;t++) {
                for(int i=0;i<4;i++) {
                    Vec3 feet=f.c.add((i%2==0?-1:1)*(5+.2*t),0,i<2?-8:8);
                    if(t>24) feet=fixed[i].add(0,-1.1,0);
                    f.party[i].setPos(feet);
                }
                var frame=f.step();
                int j=0;
                for(var s:frame.shapes()) if(s.kind()==Fx.Kind.FEATHERS) {
                    h.assertTrue(t>=24 && t<=77 && (s.color()>>>8)==1 && s.width()==t-36,"Invalid formation");
                    if(t==24) {
                        double lead=(s.b().x-f.party[j].getX())*(j%2==0?-1:1);
                        h.assertTrue(lead>1.59 && lead<1.61 && Math.abs(s.b().z-f.party[j].getZ())<.001,
                                "Lock chose the wrong runner or velocity "+j+" "+lead);
                        fixed[j]=s.b();
                    }
                    h.assertTrue(s.a().equals(sockets[j]) && s.b().equals(fixed[j]),"Arrow followed a late move "+j);
                    j++;
                }
                h.assertTrue(j==(t>=24 && t<=77?4:0),"Missing four-way snapshot at "+t);
                for(var path:frame.paths()) {
                    if(path.kind()==Fx.Cue.BOLT) {
                        h.assertTrue(t==12 && path.duration()==12 && path.from().equals(f.k.origin()),"Bad socket");
                        sockets[origins++]=path.to();
                    }
                    if(path.kind()==Fx.Cue.DART) {
                        h.assertTrue(t==36 && path.from().equals(sockets[shots]) &&
                                PatternGeometry.segment(fixed[shots],path.from(),path.to())<.001,"Late salvo or bad bearing");
                        shots++;
                    }
                }
            }
            h.assertTrue(origins==4 && shots==4 && Arrays.stream(sockets).distinct().count()==4,"Mixed locks");
            for(var runner:f.party) h.assertTrue(runner.loss==expectedDamage(12),"Stacked or missing arrow hit "+runner.loss);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void movementDiscontinuities(GameTestHelper h) {
        try(var f=new Fight(h)) {
            var p=f.party[0];
            for(int i=0;i<10;i++) {
                p.setPos(f.c.add(.45*i,0,0));
                f.step();
            }
            double capped=f.k.aim.predict(p,30,0).x-p.getX();
            h.assertTrue(capped>2.2 && capped<=2.241,"Excessive lead "+capped);
            p.setPos(f.c.add(-20,0,4));
            f.step();
            h.assertTrue(f.k.aim.predict(p,8,0).equals(p.position()),"Kept velocity over a teleport");
            for(int i=1;i<7;i++) {
                p.setPos(f.c.add(-20-.5*i,0,4));
                f.step();
            }
            h.assertTrue(f.k.aim.predict(p,8,0).equals(f.c.add(-24,0,4)),"Led off the roof");
            p.setPos(f.c.add(-22.8,0,4));
            f.step();
            h.assertTrue(f.k.aim.predict(p,8,0).x>p.getX(),"A turn retained the old bearing");
            f.k.leave(f.party[1]);
            int shots=0;
            for(int i=18;i<=36;i++)
                for(var path:f.step().paths()) if(path.kind()==Fx.Cue.DART) shots++;
            h.assertTrue(shots==3 && !f.k.aim.order().contains(f.party[1]),"Tracked a departed target");
        }
        h.succeed();
    }
}
