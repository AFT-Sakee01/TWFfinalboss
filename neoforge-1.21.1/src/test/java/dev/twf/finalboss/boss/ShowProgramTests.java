package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run the production cast clock without advancing nearby tests, players or world time. */
@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class ShowProgramTests {
    // Deliberately independent of ShowProgram: ordering, co-op IDs and phase boundaries are observable.
    private static final int[][] ORDER={
        {1,4,5,2,6,3,301,302,401,406,19},
        {101,104,7,11,8,9,12,10,303,304,409,411,200,201,202,203},
        {18,107,108,13,17,14,16,15,305,306,508,418,204,205,206,207},
        {601,606,602,607,603,608,609,604,610},
        {701,706,702,710,707,703,708,709,711,704,712}
    };

    private static final class Viewer extends FakePlayer {
        int attacked;
        Viewer(GameTestHelper h,String name,Vec3 center) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(center);
            setOnGround(true);
        }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source,float damage) { attacked++; return true; }
    }

    private static final class Stage implements AutoCloseable {
        final GameTestHelper h;
        final ApocalypseKnight boss;
        final Vec3 c;
        final Viewer host,guest;
        final AABB bounds;
        final Vec3 motion=new Vec3(.11,.035,-.079);
        List<StrawMan> group;
        int ticks;
        Stage(GameTestHelper h) {
            this.h=h;
            c=h.absoluteVec(new Vec3(12.5,72,12.5));
            host=new Viewer(h,"ShowDirector",c);
            guest=new Viewer(h,"ShowWitness",c);
            boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
            boss.prepare(new TowerArena(h.getLevel(),c,16,true),0);
            var sky=boss.arena.flight;
            bounds=new AABB(sky.minX(),sky.minY(),sky.minZ(),sky.maxX(),sky.maxY()+2,sky.maxZ());
            boss.range=new RangeSession(boss,host);
            boss.countdown=0;
        }
        List<StrawMan> dummies() {
            return h.getLevel().getEntitiesOfClass(StrawMan.class,bounds,body->body.belongsTo(boss));
        }
        RangeStats stats() { return boss.range.stats(host,false); }
        void tick() {
            boss.tickCount++;
            boss.tick();
            Fx.take(host);
            Fx.take(guest);
        }
        void observe() {
            // One airborne camera crosses the arena and circles far outside it. The second
            // stands directly in the firing lanes. Neither may be steered, hit or judged.
            double t=++ticks*.017;
            Vec3 eye=c.add(48*Math.cos(t),17+12*Math.cos(t*.71),36*Math.sin(1.3*t));
            float yaw=(float)(157*Math.sin(t)), pitch=(float)(48*Math.cos(t));
            host.setPos(eye);
            host.setYRot(yaw);
            host.setXRot(pitch);
            host.setDeltaMovement(motion);
            host.getAbilities().flying=true;
            guest.setPos(c);
            guest.setDeltaMovement(Vec3.ZERO);
            tick();
            h.assertTrue(boss.isAlive() && boss.showing() && boss.team().size()==2
                    && !boss.judgement.active(host) && !boss.judgement.active(guest)
                    && host.attacked==0 && guest.attacked==0 && host.position().equals(eye)
                    && host.getXRot()==pitch && host.getYRot()==yaw && host.getAbilities().flying
                    && host.getDeltaMovement().equals(motion) && guest.position().equals(c)
                    && guest.getDeltaMovement().lengthSqr()==0,"Show affected its audience at tick "+ticks);
        }
        void checkCard(int phase,int index) {
            int id=ORDER[phase-1][index];
            var card=RangeBook.get(id);
            var s=stats();
            String where="Show "+phase+"/"+(index+1)+" expected "+id+" got "+s.drill();
            h.assertTrue(s.state()==RangeStats.SHOW && s.timer()==phase && s.round()==index+1 && s.drill()==id
                    && s.loop() && s.control() && !boss.range.stats(guest,false).control()
                    && s.players()==2 && boss.rotation.phase==phase,where+" wrong HUD/phase");
            h.assertTrue(boss.cast!=null && boss.cast.id==card.skill() &&
                    (KnightRush.skill(id)?boss.cast instanceof KnightRush:switch(card.page()) {
                case 3 -> boss.cast instanceof RangedCast;
                case 4 -> boss.cast instanceof EchoCast;
                case 5 -> boss.cast instanceof CoopCast;
                case 6,7 -> boss.cast instanceof AerialCast;
                default -> boss.cast instanceof PatternCast;
            }),where+" wrong cast");
            var actors=boss.targets();
            h.assertTrue(actors.size()==4 && !actors.contains(host) && !actors.contains(guest)
                    && actors.contains(boss.focus()) && actors.stream().noneMatch(TowerEvents::inFight),
                    where+" viewers or unassigned actor in roster "+actors);
            var visible=dummies();
            h.assertTrue(visible.size()==4 && group.containsAll(visible),where+" missing or replaced entity "+visible);
            for(var body:group) {
                h.assertTrue(body.isAlive() && body.belongsTo(boss),where+" lost body "+body.number());
                var actor=actors.get(body.number()-1);
                h.assertTrue(body.position().distanceToSqr(actor.position())<1e-6,
                        where+" target "+body.number()+" was separated from its body");
            }
        }
        void cycle() {
            int phase=1,index=0,started=0,relayChecks=0;
            boolean hit=false,guard=false;
            group=List.copyOf(dummies());
            h.assertTrue(group.size()==4 && group.stream().map(StrawMan::number).distinct().count()==4,
                    "Expected four distinct numbered bodies, got "+group);
            var lead=group.stream().filter(body->body.number()==1).findFirst().orElseThrow();
            var runner=group.stream().filter(body->body.number()==2).findFirst().orElseThrow();
            // Include the next cycle's opener so a stalled final transition cannot pass.
            int expected=1;
            for(var phaseOrder:ORDER) expected+=phaseOrder.length;
            for(int i=0;i<20000 && started<expected;i++) {
                Vec3 priorLead=lead.position();
                observe();
                if(!hit && stats().taken()>0) {
                    h.assertTrue(stats().loss()>0 && group.stream().anyMatch(body->body.hitPulse(0)>0),"Damage failed to reach the straw body");
                    hit=true;
                }
                var cast=boss.cast;
                if(cast==null) continue;
                // Flight can advance two attack frames per tick. Sample both possible arrivals.
                if(AerialCast.isAir(cast.id) && (cast.t==34 || cast.t==35)) {
                    h.assertTrue(boss.targets().stream().allMatch(p->!p.onGround()
                            && p.getY()>c.y+1 && boss.arena.flight.contains(p.position())),
                            "Air drill left actors grounded or outside the tower at "+cast.id+"/"+cast.t+
                            " relative positions "+boss.targets().stream().map(p->p.position().subtract(c)+
                                    " ground="+p.onGround()).toList());
                }
                if(cast.t==1) {
                    checkCard(phase,index);
                    started++;
                    if(++index==ORDER[phase-1].length) {
                        index=0;
                        phase=phase%ORDER.length+1;
                    }
                }
                if(cast.id==6 && cast.t==13 && cast instanceof PatternCast) guard=group.stream().anyMatch(body->body.guarding()
                            && body.position().equals(boss.focus().position()));
                if(cast instanceof CoopCast && cast.t==CoopRules.prep(cast.id)+1) {
                    int slot=switch(cast.id) {
                        case 1,18 -> 1;
                        case 6 -> 3;
                        case 9 -> 2;
                        case 11 -> 5;
                        case 108 -> 4;
                        default -> throw new AssertionError("Unexpected relay "+cast.id);
                    };
                    Vec3 relay=boss.site(slot);
                    h.assertTrue(boss.siteOf(boss.targets().get(1))==slot && boss.siteOf(boss.targets().get(0))==0
                            && boss.arena.contains(0,lead.position()) && lead.position().distanceTo(priorLead)<=.4
                            && runner.isAlive() && runner.position().distanceToSqr(relay)<1e-6,
                            "Relay "+cast.id+" failed to reach tower "+slot);
                    if(cast.id==18) {
                        for(int j=2;j<=3;j++) {
                            var helper=boss.targets().get(j);
                            h.assertTrue(boss.siteOf(helper)==j && boss.arena.contains(j,helper.position()),
                                    "Helper "+j+" missed tower assignment");
                        }
                    }
                    relayChecks++;
                }
            }
            h.assertTrue(started==expected && relayChecks==6 && hit && guard && group.stream().noneMatch(StrawMan::guarding),
                    "Show stalled at "+started+" casts, "+relayChecks+" relays, hit="+hit+", guard="+guard);
        }
        void switches() {
            int generation=stats().generation();
            h.assertTrue(TowerEvents.range(guest,"show",2)==0 && TowerEvents.range(host,"show",6)==0
                    && stats().generation()==generation && group.stream().allMatch(StrawMan::isAlive),"Invalid phase switch replaced a show");
            for(int phase:new int[]{5,4,3,2,1}) {
                Vec3 before=host.position();
                h.assertTrue(TowerEvents.range(host,"show",phase)==1 && host.position().equals(before)
                        && group.stream().allMatch(StrawMan::isAlive) && dummies().size()==4 && group.containsAll(dummies()) && stats().generation()!=generation && stats().taken()==0,
                        "Could not switch to phase "+phase+" during a live cast");
                for(int i=0;i<100 && boss.cast==null;i++) observe();
                checkCard(phase,0);
                generation=stats().generation();
            }
            h.assertTrue(TowerEvents.range(host,"once",0)==1 && group.stream().allMatch(StrawMan::isRemoved) && dummies().isEmpty()
                    && stats().state()==RangeStats.IDLE && !boss.demo() && !boss.showing()
                    && boss.cast==null && !boss.movingBetweenCasts() && boss.spears.isEmpty()
                    && boss.targets().equals(boss.team()),"Show leaked into stationary practice");
            host.setPos(c);
            guest.setPos(c.add(1,0,0));
            h.assertTrue(TowerEvents.range(host,"once",5)==1,"Practice unavailable after show");
            for(int i=0;i<31;i++) tick();
            h.assertTrue(boss.cast instanceof PatternCast && boss.cast.id==5 && dummies().isEmpty(),
                    "Practice cast retained a stand-in");
            h.assertTrue(TowerEvents.range(host,"show",2)==1,"Show unavailable after practice");
            observe();
            h.assertTrue(dummies().size()==4,"Missing stand-ins before exit");
            var last=dummies();
            h.assertTrue(TowerEvents.leave(host)==1 && boss.isRemoved() && last.stream().allMatch(StrawMan::isRemoved) && dummies().isEmpty()
                    && !TowerEvents.inFight(host) && !TowerEvents.inFight(guest) && !EchoCast.busy(h.getLevel()),
                    "Leaving failed to remove the stand-ins or release observers");
        }
        @Override public void close() {
            boss.discard();
            Fx.take(host);
            Fx.take(guest);
            for(var body:dummies()) body.discard();
        }
    }

    @GameTest(template="arena",batch="straw_show",timeoutTicks=1200)
    public static void strawShowSequenceControlAndCleanup(GameTestHelper h) {
        StrawManMotionTests.onLoadedRoof(h,()->sequence(h));
    }

    @GameTest(template="arena",batch="castle_air")
    public static void alternatingFinalFlight(GameTestHelper h) {
        int firstKinds=0, intervals=0;
        for(int seed=0;seed<32;seed++) {
            var rotation=new Rotation(net.minecraft.util.RandomSource.create(971513L*seed));
            rotation.enter(4);
            for(int i=0;i<16;i++) {
                int regular=ORDER[3][i%8];
                h.assertTrue(rotation.peek()==regular && rotation.next(-1)==regular
                        && RangeBook.page(6).get(i%8).id()==regular,"Phase four order changed");
            }
            rotation.enter(5);
            int regularCount=0, since=0, previous=0;
            for(int i=0;i<80;i++) {
                int id=rotation.peek();
                h.assertTrue(id==rotation.peek() && id==rotation.next(-1),"Unstable phase-five preview");
                if(id==710 || id==711) {
                    if(previous==0) {
                        h.assertTrue(since==3,"First rare attack was not fourth");
                        firstKinds|=1<<(id-710);
                    } else {
                        h.assertTrue(since==4 || since==5,"Rare attack interval "+since);
                        intervals|=1<<(since-4);
                    }
                    h.assertTrue(id!=previous,"Rare attack repeated");
                    since=0;
                    previous=id;
                } else {
                    int slot=regularCount++%8;
                    h.assertTrue(id==ORDER[3][slot]+100 && id==RangeBook.page(7).get(slot).id(),
                            "Phase five skipped a strengthened attack at slot "+slot);
                    since++;
                    h.assertTrue(since<=(previous==0?3:5),"Rare attack missing");
                }
            }
            rotation.reset();
            h.assertTrue(rotation.peek()==1,"Rare attack leaked after reset");
        }
        h.assertTrue(firstKinds==3 && intervals==3,"Rare attack choice or spacing never varied");
        h.succeed();
    }
    private static void sequence(GameTestHelper h) {
        try(var s=new Stage(h)) {
            h.assertTrue(s.boss.join(s.host),"Show host admission failed");
            h.getLevel().getServer().getCommands().performPrefixedCommand(
                    s.host.createCommandSourceStack().withSuppressedOutput(),"twfboss show 1");
            h.assertTrue(s.boss.showing() && s.boss.join(s.guest),"Show command or spectator admission failed");
            s.observe();
            h.assertTrue(s.dummies().size()==4,"Missing opening straw targets "+s.dummies()+" near "+s.c);
            s.cycle();
            s.switches();
        }
        h.succeed();
    }
}
