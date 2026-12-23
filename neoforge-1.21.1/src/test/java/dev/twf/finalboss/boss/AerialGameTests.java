package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class AerialGameTests {
    private static final int[] SKILLS={601,602,603,604,701,702,703,704};
    private static final int[] DAMAGE={44,40,42,22,78,44,54,28};

    private static ApocalypseKnight fight(GameTestHelper h,EncounterTests.Pilot p,int id) {
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        Vec3 center=h.absoluteVec(new Vec3(10.5,130,10.5));
        p.setPos(center);
        k.prepare(new TowerArena(h.getLevel(),center,10,false),id);
        h.assertTrue(k.join(p),"Unable to admit pilot");
        k.countdown=0;
        return k;
    }
    private static void step(ApocalypseKnight k) {
        k.tickCount++;
        k.tick();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void castleChase(GameTestHelper h) {
        var p=new EncounterTests.Pilot(h);
        var k=fight(h,p,0);
        try {
            k.rotation.enter(3);
            k.setHealth(510);
            k.fixed(p,50000);
            h.assertTrue(k.isAlive() && k.getHealth()==500,"Skipped phase four");
            step(k);
            var low=k.center().add(111,-57,-70);
            p.setPos(low);
            for(int i=0;i<250 && k.cast==null;i++) step(k);
            h.assertTrue(k.cast instanceof AerialCast && k.cast.id==601 && k.distanceTo(p)<40 && k.airBattle()
                    && p.position().equals(low) && p.getAbilities().flying && !k.judgement.teleport(p,low),
                    "Did not pursue the pilot below the bridge");
            k.setHealth(210);
            h.assertTrue(k.hurt(p.damageSources().playerAttack(p),50000) && k.isAlive()
                    && k.getHealth()==200,"Skipped phase five");
            for(int i=0;i<340 && k.rotation.phase!=5;i++) step(k);
            h.assertTrue(k.rotation.phase==5 && k.distanceTo(p)<8,"Phase change snapped to rooftop");
            var high=k.center().add(-115,51,86);
            p.setPos(high);
            for(int i=0;i<250 && k.cast==null;i++) step(k);
            h.assertTrue(k.cast!=null && k.cast.id==701 && k.distanceTo(p)<40 && p.position().equals(high),
                    "Lost the pilot at the opposite spire");
            h.assertTrue(Fx.take(p).paths().stream().noneMatch(path->path.kind()==Fx.Cue.VERDICT),"Legal route judged");
        } finally { k.discard(); Fx.take(p); }
        h.assertTrue(!p.getAbilities().mayfly,"Flight persisted after cleanup");
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void sphericalCrossfire(GameTestHelper h) {
        Vec3 axis=new Vec3(-.47,.69,.55).normalize();
        Vec3 door=axis.scale(Starfall.GATE_DISTANCE);
        for(boolean twin:new boolean[]{false,true}) {
            int[] occupancy={0,0}, total={0,0};
            double[] spins={0,0};
            Starfall.shell(Vec3.ZERO,door,twin,0,23,(a,b,layer,index)->{
                int octant=(b.x>0?1:0)|(b.y>0?2:0)|(b.z>0?4:0);
                occupancy[layer]|=1<<octant;
                spins[layer]+=a.cross(b).dot(axis);
                total[layer]++;
                h.assertTrue(a.length()>b.length(),"Stationary row in a live shell");
                h.assertTrue(!AerialCast.crosses(door,door,a,b,Starfall.HIT),"Bullet cut through indicated gate");
                return false;
            });
            h.assertTrue(occupancy[0]==255 && total[0]>300 && spins[0]>0,"Missing a quadrant of the star volley");
            if(twin) h.assertTrue(occupancy[1]==255 && total[1]>300 && spins[1]<0,
                    "Second shell lost its depth or reverse spin");
            com.mojang.logging.LogUtils.getLogger().info("Spherical crossfire twin={} lances={}+{} octants={}+{}",
                    twin,total[0],total[1],occupancy[0],occupancy[1]);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void independentGates(GameTestHelper h) {
        var p=new EncounterTests.Pilot(h);
        var q=new EncounterTests.Pilot(h);
        var k=fight(h,p,703);
        try {
            k.countdown=1;
            q.setPos(k.center());
            h.assertTrue(k.join(q),"Second pilot not admitted");
            k.countdown=0;
            for(int i=0;i<40;i++) { step(k); Fx.take(p); Fx.take(q); }
            var sky=k.arena.flight;
            p.setPos(k.center().x,sky.minY()+.25,k.center().z);
            q.setPos(k.center().x+8,sky.maxY()-.25,k.center().z);
            for(int i=0;i<140 && k.cast==null;i++) step(k);
            h.assertTrue(k.cast instanceof AerialCast && k.cast.id==703,"Missing double spiral");
            for(var pilot:new EncounterTests.Pilot[]{p,q}) {
                var frame=Fx.take(pilot);
                var gates=frame.shapes().stream().filter(s->s.kind()==Fx.Kind.SKY_GATE).toList();
                h.assertTrue(gates.size()==1 && frame.shapes().stream().filter(s->s.kind()==Fx.Kind.SKY_SHELL).count()==1,
                        "A player received a teammate's shell");
                var gate=gates.get(0);
                h.assertTrue(gate.a().distanceTo(pilot.getBoundingBox().getCenter())<.01
                        && sky.contains(gate.b().add(0,-.9,0))
                        && (pilot==p?gate.b().y>gate.a().y+3:gate.b().y<gate.a().y-3),
                        "Gate did not bank away from the upper or lower boundary");
            }
        } finally { k.discard(); Fx.take(p); Fx.take(q); }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_air")
    public static void aerialPatterns(GameTestHelper h) {
        h.assertTrue(AerialCast.crosses(Vec3.ZERO,Vec3.ZERO,new Vec3(-6,0,0),new Vec3(6,0,0),1)
                && !AerialCast.crosses(Vec3.ZERO,Vec3.ZERO,new Vec3(-6,3,0),new Vec3(6,3,0),1),
                "Projection ignored altitude or missed a fast pass");
        for(int i=0;i<SKILLS.length;i++) {
            int id=SKILLS[i];
            for(int mode=0;mode<3;mode++) {
                var p=new EncounterTests.Pilot(h);
                var k=fight(h,p,id);
                try {
                    for(int tick=0;tick<40;tick++) { step(k); Fx.take(p); }
                    Vec3 start=k.center().add(76,-16,-84);
                    p.setPos(start);
                    for(int j=0;j<90 && k.cast==null;j++) {
                        step(k);
                        if(k.cast==null) Fx.take(p);
                    }
                    h.assertTrue(k.cast instanceof AerialCast && k.cast.id==id,"Wrong opener "+id);
                    Vec3 goal=null;
                    for(int j=0;j<300 && k.cast!=null;j++) {
                        int t=k.cast.t;
                        if(mode==1) {
                            if(id==602 || id==702) {
                                double z=Math.min(t,20)*.22;
                                double x=net.minecraft.util.Mth.clamp(t-(id==602?64:66),0,20)*.22;
                                p.setPos(start.add(x,z+x,z));
                            } else if(goal!=null && (id!=701 || t<26 || (t<78?t%26:t-78)>=14)) {
                                Vec3 d=goal.subtract(p.getBoundingBox().getCenter());
                                // Follow the same diagonal route per attack frame at the new cadence.
                                p.setPos(p.position().add(d.normalize().scale(Math.min(.32*AerialCast.rate(id),d.length()))));
                            }
                        } else if(mode==2 && t<AerialCast.duration(id)) {
                            // The old easy routes simply held one direction every tick.
                            p.setPos(start.add(id==602 || id==702?new Vec3(0,t*.32,0):new Vec3(t*.32,0,0)));
                        }
                        step(k);
                        var frame=Fx.take(p);
                        for(var s:frame.shapes()) {
                            if(s.kind()==Fx.Kind.SKY_GATE) goal=s.b();
                            if(s.kind()==Fx.Kind.COMET && s.width()<=0)
                                goal=s.b().add(CometVolley.gap(s).scale(5));
                        }
                        h.assertTrue(k.flying() && k.arena.flight.contains(k.position()) && k.team().contains(p)
                                && frame.shapes().size()<Fx.MAX_SHAPES && frame.paths().size()<Fx.MAX_PATHS,
                                "Castle attack left airspace or overflowed effects "+id+" tick "+t+
                                        " pos "+k.position()+" shapes "+frame.shapes().size()+" paths "+frame.paths().size());
                        if(t+AerialCast.frames(id,t)<=18) h.assertTrue(p.total==0,"Damage before warning "+id);
                    }
                    float expected=mode==1?0:DAMAGE[i]*KnightConfig.DAMAGE.get().floatValue();
                    h.assertTrue(mode==2?p.total>0:Math.abs(p.total-expected)<.01,"Aerial hit count "+id+" mode="+mode+
                            " expected "+expected+" got "+p.total);
                    com.mojang.logging.LogUtils.getLogger().info("Aerial dodge {} route {} damage {}",id,
                            new String[]{"hover","weave","straight"}[mode],p.total);
                    h.assertTrue(k.cast==null && k.flying() && k.recovery==(id%100==4?80:60)
                            && k.distanceTo(p)<7,"No melee counter window at remote tower "+id);
                } finally { k.discard(); Fx.take(p); }
            }
        }
        h.succeed();
    }
}
