package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class KnightCadenceTests {
    private static final class Fight implements AutoCloseable {
        final GameTestHelper h;
        final EncounterTests.Pilot pilot;
        final ApocalypseKnight k;
        Fight(GameTestHelper h,int phase) {
            this.h=h;
            pilot=new EncounterTests.Pilot(h);
            pilot.setPos(h.absoluteVec(new Vec3(10.5,80,10.5)));
            k=KnightRegistry.KNIGHT.get().create(h.getLevel());
            k.prepare(new TowerArena(h.getLevel(),pilot.position(),10,false),0);
            h.assertTrue(k.join(pilot),"Admission");
            k.countdown=0;
            if(phase>1) {
                k.rotation.enter(phase);
                k.setHealth(k.getMaxHealth()*Rotation.threshold(phase-1));
            }
        }
        Fx.Frame step() {
            k.tickCount++;
            k.tick();
            var frame=Fx.take(pilot);
            h.assertTrue(frame.shapes().size()<Fx.MAX_SHAPES,"Overflow in "+k.motion());
            return frame;
        }
        void start(int id) {
            for(int n=0;n<90 && k.cast==null;n++) step();
            h.assertTrue(k.cast!=null && k.cast.id==id && k.cast.t==1,
                    "Expected "+id+" got "+k.motion()+" rest "+k.recovery);
        }
        void finish() {
            for(int n=0;n<350 && k.cast!=null;n++) step();
            h.assertTrue(k.cast==null,"Stuck cast "+k.motion());
        }
        void rest() {
            for(int n=0;n<100 && k.movingBetweenCasts();n++) step();
            h.assertTrue(k.rest()>0 && k.recovery>0 && k.motion()==0 && !k.flying()
                    && k.allowsDamage(pilot),"No hittable grounded rest");
            int ticks=k.rest();
            for(int i=0;i<ticks;i++) {
                h.assertTrue(k.cast==null && !k.flying(),"Took off during rest");
                step();
            }
            h.assertTrue(k.rest()==0 && k.recovery==0,"Recovery clock");
        }
        @Override public void close() { k.discard(); Fx.take(pilot); }
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void groundPursuit(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            var k=f.k;
            f.start(1); f.finish();
            h.assertTrue(k.recovery==0 && k.flying() && KnightTransit.kind(k.motion())==KnightTransit.LINK,
                    "Discontinuous air combo");
            f.start(4); f.finish(); f.rest();
            f.pilot.setPos(k.center().add(0,0,8));
            f.start(19);
            Vec3 start=k.position();
            float before=f.pilot.total;
            int waves=0;
            for(int i=1;i<=KnightRush.END;i++) {
                var packet=f.step();
                h.assertTrue(!k.flying() && Math.abs(k.getY()-k.center().y)<.01,"Airborne ground pursuit");
                for(var path:packet.paths()) if(path.kind()==Fx.Cue.WAVE) {
                    h.assertTrue(i==KnightRush.RELEASE && path.duration()==15,"Early release");
                    waves++;
                }
                if(i==KnightRush.SWING) h.assertTrue(f.pilot.total>before,"No melee hit");
            }
            h.assertTrue(waves==1 && start.distanceTo(k.position())>3 && k.recovery==0 &&
                    Math.abs(f.pilot.total-before-EncounterTests.expectedDamage(26))<.01,
                    "Thrust/wave hit count or locomotion "+(f.pilot.total-before));
            f.start(5); f.finish();
            f.start(2); f.finish();
            f.start(6); f.finish(); f.rest();
            f.start(19);
            h.assertTrue(k.rotation.peek()==3,"Follow-up consumed a slot");
            k.resetTarget();
            h.assertTrue(k.rest()==0 && k.motion()==0 && k.cast==null,"Reset retained the rush");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void noRushAcrossPhase(GameTestHelper h) {
        try(var f=new Fight(h,1)) {
            f.start(1); f.finish(); f.start(4); f.finish();
            f.k.setHealth(f.k.getMaxHealth()*Rotation.threshold(1));
            for(int n=0;n<175 && f.k.cast==null;n++) f.step();
            h.assertTrue(f.k.cast instanceof EchoCast && f.k.rotation.phase==2,"Old rush replaced the salute");
            f.finish();
            f.start(101);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void rushHitsAndEvasion(GameTestHelper h) {
        for(int id:new int[]{19,610,712}) for(boolean evade:new boolean[]{false,true})
            try(var f=new Fight(h,id==19?1:AerialCast.phase(id))) {
                var k=f.k;
                k.forced=id;
                f.pilot.setPos(k.center().add(0,id==19?0:-8,6));
                f.start(id);
                boolean moved=false,turned=false;
                for(int i=0;i<60 && k.cast!=null;i++) {
                    if(evade && !moved && k.cast.t>6) {
                        moved=true;
                        f.pilot.setPos(f.pilot.position().add(6,0,0));
                    }
                    if(evade && !turned && k.cast.t>30) {
                        turned=true;
                        f.pilot.setPos(f.pilot.position().add(-6,0,0));
                    }
                    f.step();
                }
                float expected=evade?0:EncounterTests.expectedDamage(id==19?26:id==610?30:34);
                h.assertTrue(k.cast==null && Math.abs(f.pilot.total-expected)<.01,
                        "Rush "+id+" evade="+evade+" damage "+f.pilot.total+" expected "+expected);
            }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void aerialPursuit(GameTestHelper h) {
        for(int phase:new int[]{4,5}) try(var f=new Fight(h,phase)) {
            var k=f.k;
            f.pilot.setPos(k.center().add(4,-14,2));
            int[] ids=phase==4?new int[]{601,606,610,602,607}:new int[]{701,706,712,702,0};
            for(int i=0;i<ids.length;i++) {
                int id=ids[i]==0?k.rotation.peek():ids[i];
                f.start(id);
                var move=k.cast;
                h.assertTrue(k.flying() && k.rapid(),"Missing accelerated flight");
                int age=0,waves=0;
                while(k.cast==move && age<240) {
                    int expected=Math.min(AerialCast.duration(id),1+(int)(age*(phase==4?2:1.5)));
                    if(move.t<AerialCast.duration(id)) h.assertTrue(move.t==expected,
                            "Lost frame in "+id+" at "+age+" got "+move.t);
                    var packet=f.step();
                    age++;
                    for(var path:packet.paths()) if(path.kind()==Fx.Cue.WAVE) {
                        h.assertTrue(path.duration()==(phase==4?8:10),"Flight cue off clock");
                        waves++;
                    }
                    h.assertTrue(k.flying(),"Fell back to the main roof in "+id);
                }
                h.assertTrue(k.cast==null,"Missed handoff");
                if(i<4) h.assertTrue(k.recovery==0,"Unscheduled hover in "+id);
                if(i==2) h.assertTrue(waves==1 && k.getY()<k.center().y,"Rush missed pilot below roof");
            }
            h.assertTrue(k.recovery==36 && k.allowsDamage(f.pilot),"Missing flying counter window");
            Vec3 pos=k.position();
            for(int n=0;n<9;n++) f.step();
            h.assertTrue(k.flying() && pos.distanceTo(k.position())>.15,"Stationary hover");
        }
        h.succeed();
    }
}
