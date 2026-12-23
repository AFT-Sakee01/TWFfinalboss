package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class BarrageProgramTests {
    private static final class Viewer extends FakePlayer {
        int hits;
        Viewer(GameTestHelper h,String name,Vec3 feet) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(feet);
            setOnGround(true);
        }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source,float amount) { hits++; return true; }
    }

    @GameTest(template="arena",batch="single_show")
    public static void repeatOneAgainstFour(GameTestHelper h) {
        Vec3 c=h.absoluteVec(new Vec3(12.5,74,12.5));
        var host=new Viewer(h,"TargetsHost",c);
        var guest=new Viewer(h,"TargetsWatcher",c);
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(new TowerArena(h.getLevel(),c,16,true),0);
        k.range=new RangeSession(k,host);
        k.countdown=0;
        try {
            h.assertTrue(k.join(host),"Host admission");
            h.getLevel().getServer().getCommands().performPrefixedCommand(
                    host.createCommandSourceStack().withSuppressedOutput(),"twfboss targets");
            h.assertTrue(k.join(guest) && k.showing() && k.range.stats(host,false).single()
                    && k.range.stats(host,false).drill()==302,"Default four-target show");
            var roster=k.targets();
            h.assertTrue(TowerEvents.range(guest,"targets",7)==0 && TowerEvents.range(host,"targets",4010)==0
                    && TowerEvents.range(host,"targets",0)==0,"Invalid command accepted");
            for(var entry:RangeBook.ALL) {
                h.assertTrue(TowerEvents.range(host,"targets",entry.id())==1 && k.targets().equals(roster)
                        && k.range.stats(host,false).single() && k.range.stats(host,false).drill()==entry.id(),
                        "Failed to seek "+entry.name());
            }
            h.assertTrue(RangeBook.ALL.size()==63,"Incomplete drill book");
            for(int drill:new int[]{19,606,610,706,710,711,712}) {
                // Switch away first: the preceding seek loop finishes on the final drill.
                TowerEvents.range(host,"targets",1);
                h.getLevel().getServer().getCommands().performPrefixedCommand(
                        host.createCommandSourceStack().withSuppressedOutput(),"twfboss targets "+drill);
                h.assertTrue(k.range.stats(host,false).drill()==drill,"Drill rejected by command "+drill);
            }
            for(int id:new int[]{605,705}) h.assertTrue(!AerialCast.isAir(id)
                    && TowerEvents.range(host,"targets",id)==0,"Takeoff is not a drill");
            for(int id:new int[]{302,7,401,203,5,104,18,19,305,601,606,610,706,704,710,711,712}) {
                TowerEvents.range(host,"targets",id);
                int rounds=0, locks=0;
                for(int i=0;i<1080 && rounds<3;i++) {
                    k.tickCount++;
                    k.tick();
                    Fx.take(host);
                    Fx.take(guest);
                    var s=k.range.stats(host,false);
                    h.assertTrue(s.single() && s.drill()==id && k.targets().equals(roster) && s.control()
                            && !k.range.stats(guest,false).control(),"Drill escaped single mode");
                    if(id<600 && k.recovery>0)
                        h.assertTrue(s.round()==rounds && (id!=305 || k.movingBetweenCasts() || k.rest()==100),
                                "Next round or clipped rest during recovery "+id);
                    if(k.cast==null) continue;
                    if(k.cast.t==1) {
                        h.assertTrue(s.round()==rounds+1 && k.focus()==roster.get(id==401?0:rounds),
                                "Incorrect lead "+id+" iteration "+rounds);
                        if(KnightRush.skill(id)) h.assertTrue(k.cast instanceof KnightRush
                                && (s.targets()&15)==(1<<rounds),"Missing rush lock "+id+" iteration "+rounds);
                        rounds++;
                    }
                    if(k.cast.t==25 && id==302 && (s.targets()&15)==15) locks++;
                    if(id==7 && (k.cast.t-1)%32==0 && k.cast.t<=65)
                        h.assertTrue((s.targets()&15)==(1<<((rounds-1+k.cast.t/32)%4)),"Wrong pin lock");
                }
                h.assertTrue(rounds==3 && (id!=302 || locks==2) && host.hits==0 && guest.hits==0,
                        "Failed solo repeats "+id+" rounds "+rounds);
            }
            h.assertTrue(TowerEvents.range(host,"show",2)==1 && k.range.stats(host,false).targets()==0
                    && !k.range.stats(host,false).single(),"Switch retained targets");
        } finally {
            k.discard();
            Fx.take(host);
            Fx.take(guest);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="barrage_show",timeoutTicks=1200)
    public static void barragePlaylistAndExit(GameTestHelper h) {
        StrawManMotionTests.onLoadedRoof(h,()->playlist(h));
    }
    private static void playlist(GameTestHelper h) {
        Vec3 c=h.absoluteVec(new Vec3(12.5,74,12.5));
        var host=new Viewer(h,"BarrageHost",c);
        var guest=new Viewer(h,"BarrageWatcher",c);
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        k.prepare(new TowerArena(h.getLevel(),c,16,true),0);
        k.range=new RangeSession(k,host);
        k.countdown=0;
        try {
            h.assertTrue(k.join(host),"Host admission");
            h.getLevel().getServer().getCommands().performPrefixedCommand(
                    host.createCommandSourceStack().withSuppressedOutput(),"twfboss barrage");
            h.assertTrue(k.showing() && k.join(guest) && ShowProgram.barrageSize()==9,"Missing nine-shot programme");
            h.assertTrue(TowerEvents.range(guest,"barrage",0)==0 && TowerEvents.range(guest,"show",1)==0,
                    "Guest changed playback");
            int[] ids={305,302,306,301,303,304,1,101,2};
            int[] phases={3,1,3,1,2,2,1,2,1};
            int played=0;
            double[] travel=new double[4];
            Vec3[] prior=new Vec3[4], start=new Vec3[4];
            for(int j=0;j<4;j++) prior[j]=start[j]=k.targets().get(j).position();
            var bounds=new AABB(c,c).inflate(18);
            var bodies=new StrawMan[4];
            for(int i=0;i<4000 && played<=ids.length;i++) {
                Vec3 camera=c.add(31*Math.cos(i*.013),13,31*Math.sin(i*.013));
                host.setPos(camera);
                host.setYRot(132);
                host.setXRot(-17);
                host.getAbilities().flying=true;
                k.tickCount++;
                k.tick();
                Fx.take(host);
                Fx.take(guest);
                if(i==0) {
                    var first=h.getLevel().getEntitiesOfClass(StrawMan.class,bounds,b->b.belongsTo(k));
                    h.assertTrue(first.size()==4 && first.stream().map(StrawMan::number).distinct().count()==4,
                            "Missing or duplicate opening actors");
                    for(var body:first) bodies[body.number()-1]=body;
                }
                var s=k.range.stats(host,false);
                h.assertTrue(s.barrage() && s.loop() && s.players()==2 && host.hits==0 && guest.hits==0
                        && host.position().equals(camera) && host.getYRot()==132 && host.getXRot()==-17
                        && host.getAbilities().flying && guest.position().equals(c) && !k.judgement.active(host),
                        "Barrage steered or struck a spectator at "+i);
                h.assertTrue(k.targets().size()==4 && k.targets().contains(k.focus()),"Bad barrage roster");
                for(int j=0;j<4;j++) {
                    Vec3 current=k.targets().get(j).position();
                    h.assertTrue(bodies[j].isAlive() && bodies[j].position().equals(current),
                            "Body "+j+" lost synchronization at "+i);
                    double step=prior[j].distanceTo(current);
                    h.assertTrue(k.arena.onDeck(current) && step<=.391,"Target "+j+" escaped or warped at "+i);
                    if(i==31) h.assertTrue(Math.abs(current.x-start[j].x)>4,"Static opening runner "+j);
                    travel[j]+=step;
                    prior[j]=current;
                }
                if(k.cast==null || k.cast.t!=1) continue;
                int n=played%ids.length;
                h.assertTrue(s.round()==n+1 && s.drill()==ids[n] && k.cast.id==ids[n]
                        && k.rotation.phase==phases[n] && k.cast.name().equals(RangeBook.get(ids[n]).name())
                        && (n<6?k.cast instanceof RangedCast:k.cast instanceof PatternCast),
                        "Incorrect barrage attack at "+played+" got "+s.drill());
                h.assertTrue(!k.team().contains(k.focus()),"Barrage selected a viewer");
                played++;
            }
            var result=k.range.stats(host,false);
            h.assertTrue(played==10 && java.util.Arrays.stream(travel).allMatch(d->d>60) && result.taken()>0 && result.loss()>0,
                    "Barrage stalled, static or missed every target");
            for(int phase=1;phase<=3;phase++) {
                h.assertTrue(TowerEvents.range(host,"show",phase)==1,"Cannot switch to phase "+phase);
                var s=k.range.stats(host,false);
                h.assertTrue(!s.barrage() && s.timer()==phase && s.round()==1
                        && s.drill()==RangeBook.page(phase-1).get(0).id() && s.taken()==0,
                        "Phase retained the barrage position");
            }
            h.assertTrue(TowerEvents.range(host,"barrage",0)==1 && k.range.stats(host,false).drill()==305,
                    "Barrage failed to restart");
            h.assertTrue(TowerEvents.leave(host)==1 && !TowerEvents.inFight(guest)
                    && java.util.Arrays.stream(bodies).allMatch(StrawMan::isRemoved)
                    && h.getLevel().getEntitiesOfClass(StrawMan.class,bounds,b->b.belongsTo(k)).isEmpty(),"Barrage leaked after exit");
        } finally {
            k.discard();
            Fx.take(host);
            Fx.take(guest);
        }
        h.succeed();
    }
}
