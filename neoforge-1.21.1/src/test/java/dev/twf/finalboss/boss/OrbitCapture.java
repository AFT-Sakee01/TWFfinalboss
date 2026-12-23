package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Opt-in, isolated developer capture. Never installed in the mod or interactive demo. */
final class OrbitCapture {
    private static final int[] MOVES={7,14,302};
    private static final int[] FLOW_MOVES={7,14,302,107};
    private final boolean flow;
    // Test-only flight from the starting parapet into a high-speed orbit.
    // The ordinary demonstration never moves the player or takes over the camera.
    private final RitualFilm ritual=KnightRangeDemo.RITUAL?new RitualFilm():null;
    private final CadenceFilm cadence=KnightRangeDemo.CADENCE?new CadenceFilm():null;
    private final boolean dodge=KnightRangeDemo.FINALE && ritual==null && Boolean.getBoolean("twffinalboss.knightDodgeCheck");
    private int ending=-1;
    private final boolean patrolCamera=dodge && Boolean.getBoolean("twffinalboss.patrolCamera");
    private java.util.function.Consumer<Fx.Frame> gameplay;
    private Fx.Shape missile;
    private Vec3 chaseSide;
    private int lastShot=-1;
    private boolean oldHud;
    private void followRocket(Minecraft mc) {
        oldHud=mc.options.hideGui;
        mc.options.hideGui=true;
        gameplay=Fx.receive;
        Fx.receive=frame -> {
            gameplay.accept(frame);
            missile=null;
            for(var shot:frame.shapes()) {
                if(shot.kind()!=Fx.Kind.PATROL_SEEKER && shot.kind()!=Fx.Kind.PATROL_BLUE) continue;
                if((shot.color()&7)!=0) continue;
                if(missile!=null && missile.color()>>5>=shot.color()>>5) continue;
                missile=shot;
            }
        };
    }
    // The test camera rides beside an actual received missile segment.
    // Keep the tower behind the lens to silhouette the trail against the sky.
    private void sideShot(ViewportEvent.ComputeCameraAngles angles,Vec3 center,float partial) {
        Vec3 dir=missile.b().subtract(missile.a()).normalize();
        if(missile.color()!=lastShot) {
            lastShot=missile.color();
            chaseSide=new Vec3(dir.z,0,-dir.x).normalize();
            if(chaseSide.dot(missile.a().subtract(center))>0) chaseSide=chaseSide.reverse();
            LogUtils.getLogger().info("Patrol camera {} shot {} tick {} at {} ms",missile.kind(),
                    lastShot>>5,observed,System.nanoTime()/1_000_000);
        }
        double life=Math.abs(missile.width())-1+partial;
        Vec3 focus=missile.a().lerp(missile.b(),partial);
        double ease=ramp(life,0,9);
        Vec3 eye=focus.add(chaseSide.scale(14+5*ease)).add(0,3,0).subtract(dir.scale(3+7*ease));
        look(angles,eye,focus.add(dir.scale(1.8*ease)));
    }
    private Vec3 orbitOrigin;
    private net.minecraft.client.CameraType previousCamera;
    private static void fly(Minecraft mc,Vec3 target,double speed) {
        var p=mc.player;
        if(!p.getAbilities().flying) {
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
        }
        Vec3 v=target.subtract(p.position());
        p.setDeltaMovement(v.length()>speed?v.normalize().scale(speed):v);
    }
    private void pilot(Minecraft mc,RangeStats stats) {
        var p=mc.player;
        if(observed==1) {
            if(patrolCamera) followRocket(mc);
            previousCamera=mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            orbitOrigin=p.position().add(0,0,-12);
        }
        if(statsTaken!=stats.taken()) LogUtils.getLogger().info("Flight contact at tick {} damage total {}",observed,stats.loss());
        statsTaken=stats.taken();
        Vec3 destination=orbitOrigin.add(OuterFlight.offset(observed-40,50,OuterFlight.SPEED));
        fly(mc,destination,1.06);
    }
    private int statsTaken;
    void outro(Minecraft mc,int age) {
        ending=age;
        if(age==0 || age==20 || age==84)
            LogUtils.getLogger().info("Knight collapse age {} at {} ms",age,System.nanoTime()/1_000_000);
        if(gameplay!=null) {
            Fx.receive=gameplay;
            gameplay=null;
            mc.options.hideGui=oldHud;
            missile=null;
        }
        if(dodge) mc.player.setDeltaMovement(Vec3.ZERO);
        else mc.options.hideGui=true;
    }
    void land(Minecraft mc,Vec3 home) {
        if(!dodge || orbitOrigin==null) return;
        var p=mc.player;
        if(p.position().distanceToSqr(home)>.002) {
            Vec3 above=home.add(0,39,0);
            if(home.subtract(p.position()).horizontalDistanceSqr()>.002)
                fly(mc,above,1.22);
            else fly(mc,home,1.1);
            return;
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.getAbilities().flying=false;
        p.onUpdateAbilities();
        mc.options.setCameraType(previousCamera);
        orbitOrigin=null;
        LogUtils.getLogger().info("Knight dodge run finished at {} radius 50 speed {} with {} contacts",p.position(),OuterFlight.SPEED,statsTaken);
    }
    private Method position,rotation;
    private ApocalypseKnight knight;
    private final Set<String> sounds=new HashSet<>();
    private int index=-1, observed;
    private Vec3 lastFocus,focus;
    private boolean recording;

    OrbitCapture(boolean flow) { this.flow=flow; }

    boolean advance(Minecraft mc,ApocalypseKnight boss,RangeStats stats,int ticks) {
        knight=boss;
        mc.gui.getChat().clearMessages(false);
        mc.getToasts().clear();
        if(cadence!=null) return cadence.advance(mc,boss,++observed);
        if(KnightRangeDemo.FINALE) {
            if(stats.state()!=RangeStats.DEMO) throw new IllegalStateException("Missing survival finale");
            if(ritual!=null) return ritual.advance(mc,boss,++observed);
            if(++observed%200==40) LogUtils.getLogger().info("Knight finale tick {} HP {} location {} hits {}",observed,knight.getHealth(),knight.position(),stats.taken());
            if(dodge) pilot(mc,stats);
            else if(observed>=590) mc.options.hideGui=true;
            return false; // Natural exit, including the last barrage frame.
        }
        if(KnightRangeDemo.WARDS) return wards(mc,stats);
        if(KnightRangeDemo.PACE) return pace(mc,stats);
        if(KnightRangeDemo.AIR) return air(mc,stats);
        if(KnightRangeDemo.TARGETS) return targets(mc,stats);
        if(KnightRangeDemo.BARRAGE) return barrage(mc,stats);
        if(KnightRangeDemo.SHOW) return demonstrate(mc,stats);
        mc.options.hideGui=true;
        if(flow) return follow(stats);
        if(index<0 && ticks>=12 || index>=0 && stats.drill()==MOVES[index] && stats.state()==RangeStats.RECOVER) {
            if(++index==MOVES.length) {
                checkSounds();
                return true;
            }
            recording=false;
            KnightBattleSmoke.send(mc,"twfboss range once "+MOVES[index]);
        }
        return false;
    }
    private static final int[] WARDS={411,401,508,418,108,104}, THROUGH={146,158,163,230,102,85};
    private boolean wards(Minecraft mc,RangeStats stats) {
        observed++;
        int id=WARDS[paceIndex];
        if(stats.drill()==id && knight.motion()==(id>400?400-id:id) && started==0) {
            started=observed;
            LogUtils.getLogger().info("Knight wards move {} at {} ms, tick {}",id,System.nanoTime()/1_000_000,observed);
        }
        if(started==0 || observed-started<THROUGH[paceIndex]) return false;
        if(++paceIndex==WARDS.length) {
            LogUtils.getLogger().info("Knight wards passed four cooperative and two individual moves");
            return true;
        }
        started=0;
        mc.player.connection.sendCommand("twfboss targets "+WARDS[paceIndex]);
        return false;
    }

    private static final int[] PACES={104,18,304,5,4,15}, END={85,172,242,58,67,114};
    private int paceIndex, started;
    private boolean seenRest;
    private boolean pace(Minecraft mc,RangeStats stats) {
        observed++;
        int id=PACES[paceIndex];
        if(stats.drill()==id && knight.motion()==id && started==0) {
            started=observed;
            LogUtils.getLogger().info("Knight pace move {} at {} ms, tick {}",id,System.nanoTime()/1_000_000,observed);
        }
        if(knight.rest()>0 && !seenRest && started>0) {
            if(id==5 && knight.rest()!=24 || id==304 && knight.rest()!=100)
                throw new IllegalStateException("Wrong grounded window "+knight.rest());
            seenRest=true;
            LogUtils.getLogger().info("Knight pace grounded {} ticks for {}",knight.rest(),id);
        }
        if(started==0 || observed-started<END[paceIndex]) return false;
        if((id==304 || id==5) && !seenRest) throw new IllegalStateException("No grounded window for "+id);
        if(++paceIndex==PACES.length) {
            LogUtils.getLogger().info("Knight pace passed with six casts and two recoveries");
            return true;
        }
        started=0;
        seenRest=false;
        mc.player.connection.sendCommand("twfboss targets "+PACES[paceIndex]);
        return false;
    }
    private static final int[] SKY={601,606,602,607,603,608,609,604,610,701,706,702,710,707,703,708,709,711,704,712};
    // motionTime reports attack frames even when several are simulated per server tick.
    private static final int[] SKY_STILLS={35,74,45,31,58,31,41,40,KnightRush.RELEASE+3,
            59,67,50,53,23,62,30,136,50,60,KnightRush.RELEASE+3};
    private int stills;
    private Vec3 previousEye,airEye;
    static boolean clear(Minecraft mc,Vec3 eye,Vec3 target) {
        return mc.level.clip(new ClipContext(eye,target,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,mc.player)).getType()==HitResult.Type.MISS;
    }
    private void trackCastleFlight(Minecraft mc) {
        Vec3 rider=knight.position().add(0,1.65,0);
        var pilots=mc.level.getEntitiesOfClass(StrawMan.class,knight.getBoundingBox().inflate(96));
        Vec3 group=Vec3.ZERO, lead=null,marked=null;
        for(var actor:pilots) {
            group=group.add(actor.position().add(0,1.2,0));
            if(actor.number()==1) lead=actor.position().add(0,1.2,0);
            if(actor.marked()) marked=actor.position().add(0,1.2,0);
        }
        group=pilots.isEmpty()?rider:group.scale(1./pilots.size());
        int move=knight.motion();
        boolean personal=move==603 || move==604 || move==703 || move==704 || move==710 || move==711 || move==609 || move==709;
        if(lead!=null && personal)
            group=group.lerp(lead,.88);
        if(marked!=null && (move==607 || move==608 || move==707 || move==708)) group=marked;
        double u=opening(observed);
        lastFocus=focus==null?rider:focus;
        boolean feathers=move==608 || move==708;
        focus=lastFocus.lerp(rider.lerp(group,(feathers?.93:.67)*u),feathers?.27:.17);
        // Frame the actual formation independently of the observer on the roof. Rise
        // over intervening parapets before easing back to a side view of the bridge.
        double bearing=.93*Math.sin(observed*.0041);
        Vec3 side=new Vec3(34*Math.sin(bearing),16+6*Math.sin(observed*.015),34*Math.cos(bearing));
        Vec3 offset=new Vec3(6,8,40).lerp(side,u);
        if(move==603 || move==703 || move==710) offset=offset.scale(1.48);
        Vec3 eye=focus.add(offset);
        for(int i=1;i<=6 && (!clear(mc,eye,group) || !feathers && !clear(mc,eye,rider));i++) {
            double factor=1-i*.12;
            eye=focus.add(offset.x*factor,offset.y+i*5,offset.z*factor);
        }
        if(feathers && !clear(mc,eye,group)) {
            for(int i=0;i<12;i++) {
                Vec3 probe=group.add(new Vec3(19,14,0).yRot((float)(Math.PI*i/6)));
                if(clear(mc,probe,group)) { eye=probe; break; }
            }
        }
        previousEye=airEye==null?eye:airEye;
        airEye=previousEye.lerp(eye,eye.y>previousEye.y+1?.21:.12);
        if(!mc.level.getBlockState(net.minecraft.core.BlockPos.containing(airEye)).isAir()) airEye=eye;
    }
    private boolean air(Minecraft mc,RangeStats stats) {
        if(stats.state()!=RangeStats.SHOW) throw new IllegalStateException("Missing aerial demonstration");
        mc.options.hideGui=true;
        observed++;
        trackCastleFlight(mc);
        if(stats.timer()==1 && index==SKY.length-1) {
            if(stills!=SKY.length) throw new IllegalStateException("Not all aerial attacks were rendered");
            LogUtils.getLogger().info("Knight air check passed, {} attacks in {} ticks",stills,observed);
            return true;
        }
        int move=knight.motion();
        if(!AerialCast.isAir(move) || index>=0 && move==SKY[index]) return false;
        if(++index>=SKY.length || move!=SKY[index]) throw new IllegalStateException("Unexpected aerial move "+move);
        LogUtils.getLogger().info("Knight air move {} at {} ms, observer tick {}",move,System.nanoTime()/1_000_000,observed);
        return false;
    }
    private static final int[] BARRAGE={305,302,306,301,303,304,1,101,2};
    private int fourLocks;
    private final Vec3[] start=new Vec3[4];
    private final double[] distance=new double[4];
    private int previousFlags, volleys;
    private boolean targets(Minecraft mc,RangeStats stats) {
        observed++;
        if(!stats.single()) throw new IllegalStateException("Expected four-target drill");
        if(stats.drill()==302) {
            int flags=stats.targets()&15;
            if(flags==15 && previousFlags==0) {
                volleys++;
                LogUtils.getLogger().info("Knight targets four locks round {} at {} ms",stats.round(),System.nanoTime()/1_000_000);
            }
            previousFlags=flags;
            if(menuTicks==0 && stats.round()>2 || observed>450) throw new IllegalStateException("Missing paired four-lock sequence "+volleys);
            if(volleys>=2 && stats.round()==2 && knight.motion()==302 && knight.motionTime(knight.tickCount)>=62 && menuTicks==0) {
                if(volleys!=2) throw new IllegalStateException("Expected two distinct simultaneous locks");
                RangeClient.open();
                menuTicks=1;
            }
            if(menuTicks>0 && ++menuTicks==36) {
                if(!(mc.screen instanceof RangeScreen screen)) throw new IllegalStateException("Missing targets panel");
                index=0;
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN,0,0);
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_T,0,0);
            }
            return false;
        }
        if(stats.drill()!=304) throw new IllegalStateException("Unexpected selection "+stats.drill());
        int mask=stats.targets()&15;
        if(mask!=0 && mask!=previousFlags) {
            if(mask!=(1<<index)) throw new IllegalStateException("Wrong target sequence "+mask);
            index++;
        }
        previousFlags=mask;
        if(knight.motion()==304 && knight.motionTime(knight.tickCount)>95) {
            if(index!=2) throw new IllegalStateException("Rebound missed a target");
            LogUtils.getLogger().info("Knight targets passed, two volleys, panel switch and two distinct rebound locks");
            return true;
        }
        return false;
    }
    private boolean barrage(Minecraft mc,RangeStats stats) {
        if(!stats.barrage()) throw new IllegalStateException("Expected barrage preview");
        observed++;
        int move=knight.motion();
        if(observed>15) {
            var group=mc.level.getEntitiesOfClass(StrawMan.class,knight.getBoundingBox().inflate(88));
            int mask=0, marked=0;
            for(var body:group) {
                int j=body.number()-1;
                mask|=1<<j;
                if(body.marked()) marked|=1<<j;
                if(start[j]==null) start[j]=body.position();
                distance[j]=Math.max(distance[j],body.position().distanceTo(start[j]));
            }
            if(group.size()!=4 || mask!=15) throw new IllegalStateException("Missing training bodies "+mask);
            if(move==302 && marked==15 && (stats.targets()&15)==15 && ++fourLocks==1)
                LogUtils.getLogger().info("Knight four simultaneous locks at {} ms",System.nanoTime()/1_000_000);
        }
        if(move!=stats.drill() || index>=0 && move==BARRAGE[index]) return false;
        index++;
        if(index==BARRAGE.length) {
            if(move!=BARRAGE[0] || stats.taken()==0) throw new IllegalStateException("Missing barrage loop/hits");
            if(fourLocks<5 || java.util.Arrays.stream(distance).anyMatch(d->d<10))
                throw new IllegalStateException("Four-target tracking failed. Ticks "+fourLocks);
            LogUtils.getLogger().info("Knight barrage passed, {} hits, {} four-lock ticks, displacements {}",
                    stats.taken(),fourLocks,java.util.Arrays.toString(distance));
            return true;
        }
        if(move!=BARRAGE[index]) throw new IllegalStateException("Bad barrage index "+index+" move "+move);
        LogUtils.getLogger().info("Knight barrage {} at {} ms, tick {}",move,System.nanoTime()/1_000_000,observed);
        return false;
    }
    private int lastPhase,menuTicks,seenHits,phaseStart;
    private boolean demonstrate(Minecraft mc,RangeStats s) {
        if(s.state()!=RangeStats.SHOW) throw new IllegalStateException("No training dummy mode");
        observed++;
        if(s.timer()!=lastPhase) {
            lastPhase=s.timer();
            phaseStart=observed;
            menuTicks=0;
            LogUtils.getLogger().info("Knight show phase {} starts {} id {}",lastPhase,System.nanoTime()/1_000_000,s.drill());
        }
        if(observed>8 && mc.level.getEntitiesOfClass(StrawMan.class,knight.getBoundingBox().inflate(100)).size()!=4)
            throw new IllegalStateException("Missing training model");
        seenHits=Math.max(seenHits,s.taken());
        if(menuTicks>0) {
            if(++menuTicks==29) {
                if(!(mc.screen instanceof RangeScreen screen)) throw new IllegalStateException("No selector");
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_1+lastPhase,0,0);
            }
            return false;
        }
        int move=knight.motion();
        float t=knight.motionTime(knight.tickCount);
        if((lastPhase==1 && move==4 && t>=37) || (lastPhase==2 && move==101 && t>=82)) {
            RangeClient.open();
            menuTicks=1;
        }
        if(lastPhase==3 && move==14 && t>=70) {
            LogUtils.getLogger().info("Knight show phase switching passed, {} straw hits",seenHits);
            if(seenHits==0) throw new IllegalStateException("No straw impacts");
            return true;
        }
        return false;
    }
    private boolean follow(RangeStats stats) {
        if(stats.state()!=RangeStats.DEMO) throw new IllegalStateException("Expected live orbit demo: "+stats);
        observed++;
        // Filter in simulation time. Render interpolation below keeps the pan continuous at
        // different frame rates, including through takeoff, landing and recovery.
        Vec3 rider=knight.position().add(0,1.7,0);
        lastFocus=focus==null?rider:focus;
        focus=lastFocus.lerp(rider,.16);
        int motion=knight.motion();
        if(KnightOrbit.direction(motion)==0) return false;
        if(index<0 || motion!=FLOW_MOVES[index]) {
            if(++index>=FLOW_MOVES.length || motion!=FLOW_MOVES[index])
                throw new IllegalStateException("Unexpected orbit move "+motion+" at "+index);
            LogUtils.getLogger().info("Knight flow move {} at {} ms, observer tick {}",motion,System.nanoTime()/1_000_000,observed);
        }
        if(index!=FLOW_MOVES.length-1 || knight.motionTime(knight.tickCount)<40) return false;
        checkSounds();
        return true;
    }
    private void checkSounds() {
        LogUtils.getLogger().info("Knight orbit sounds {}",sounds);
        if(!sounds.containsAll(Set.of("knight.bolt","knight.gallop","knight.rush","knight.cleave","knight.crush","knight.spurs","knight.fracture","knight.specter")))
            throw new IllegalStateException("Missing sound cues "+sounds);
    }
    void sound(SoundInstance sound) {
        if(sound==null || !sound.getLocation().getNamespace().equals("twffinalboss")) return;
        sounds.add(sound.getLocation().getPath());
        LogUtils.getLogger().info("Knight sound {} {}",System.nanoTime()/1_000_000,sound.getLocation().getPath());
    }
    boolean frame(Minecraft mc,RangeStats stats) throws IOException {
        if(KnightRangeDemo.AIR && stills==index && knight.motion()==SKY[index]
                && knight.motionTime(knight.tickCount)>=SKY_STILLS[index]) {
            KnightRangeDemo.save(mc,"air-"+SKY[index]+".png");
            stills++;
        }
        // Of the 40 preparation ticks, the last 24 are already the takeoff animation.
        if(KnightRangeDemo.SHOW) return observed>=4 && stats.state()==RangeStats.SHOW;
        if(flow) return observed>0 && stats.state()==RangeStats.DEMO;
        if(index<0 || index>=MOVES.length || stats.drill()!=MOVES[index] || stats.state()!=RangeStats.CAST) return false;
        if(!recording) {
            var wav=mc.gameDirectory.toPath().resolve("orbit-sound.wav");
            LogUtils.getLogger().info("Knight orbit clip {} {} wave bytes {}",stats.drill(),System.nanoTime()/1_000_000,
                    Files.exists(wav)?Files.size(wav):0);
            recording=true;
        }
        return true;
    }
    void firstFrame(Minecraft mc,long frameMillis) throws IOException {
        var wav=mc.gameDirectory.toPath().resolve("orbit-sound.wav");
        // frameMillis is exactly the basename of the first PNG in range-film-*.
        LogUtils.getLogger().info("Knight flow clip start {} wave bytes {}",frameMillis,Files.size(wav));
    }
    // Ease into a closer view of each handoff. Keep the same camera and continuous audio.
    private double detail(double tick) {
        double d=Math.min(Math.abs(tick-169),Math.min(Math.abs(tick-350),Math.abs(tick-541)));
        double u=Math.max(0,Math.min(1,(65-d)/45));
        return u*u*(3-2*u);
    }
    private static double ramp(double tick,double start,double end) {
        double u=Math.min(1,Math.max(0,(tick-start)/(end-start)));
        return u*u*(3-2*u);
    }
    private static double opening(double tick) {
        double u=Math.min(1,Math.max(0,(tick-16)/56));
        return u*u*(3-2*u);
    }
    void viewport(ViewportEvent event,Vec3 center) {
        if(knight==null || !flow && (index<0 || index>=MOVES.length)) return;
        if(cadence!=null) {
            if(event instanceof ViewportEvent.ComputeFov fov && fov.usedConfiguredFov()) fov.setFOV(49);
            if(event instanceof ViewportEvent.ComputeCameraAngles angles) {
                var shot=cadence.frame((float)event.getPartialTick());
                if(shot!=null) look(angles,shot.eye(),shot.aim());
            }
            return;
        }
        if(ritual!=null) {
            if(event instanceof ViewportEvent.ComputeFov fov && fov.usedConfiguredFov()) fov.setFOV(48);
            if(event instanceof ViewportEvent.ComputeCameraAngles angles) {
                var shot=ritual.frame(knight,(float)event.getPartialTick());
                look(angles,shot.eye(),shot.aim());
            }
            return;
        }
        double collapse=ending>=0?1:ramp(observed+event.getPartialTick(),588,633);
        double after=ending<0?0:ending+event.getPartialTick();
        double wave=ramp(after,15,39);
        if(event instanceof ViewportEvent.ComputeFov fov && fov.usedConfiguredFov())
            fov.setFOV(KnightRangeDemo.FINALE?68-(dodge?0:28*collapse*(1-wave)):KnightRangeDemo.AIR?16+33*opening(observed+event.getPartialTick()):
                    KnightRangeDemo.SHOW?58:flow?55-31*detail(observed+event.getPartialTick()):MOVES[index]==14?68:62);
        if(!(event instanceof ViewportEvent.ComputeCameraAngles angles)) return;
        float partial=(float)event.getPartialTick();
        if(KnightRangeDemo.FINALE) {
            double t=observed+partial;
            if(patrolCamera && missile!=null) { sideShot(angles,center,partial); return; }
            if(dodge) {
                Vec3 actor=Minecraft.getInstance().player.getPosition(partial).add(0,1.2,0);
                Vec3 r=actor.subtract(center).multiply(1,0,1).normalize();
                Vec3 side=new Vec3(r.z,0,-r.x);
                double bank=4+2.7*Math.sin(t*.018);
                Vec3 eye=actor.add(r.scale(11.5)).add(side.scale(-bank)).add(0,5.4,0);
                Vec3 focus=actor.lerp(center.add(0,15,0),.12).add(side.scale(1.9));
                look(angles,eye,focus);
                return;
            }
            double widen=ramp(t,76,158);
            double dial=ramp(t,180,210)-ramp(t,237,288);
            double eclipse=ramp(t,389,448)-ramp(t,470,514)+ramp(t,551,608);
            double a=.011*t-.32-.52*(ramp(t,417,490)-ramp(t,514,565));
            double r=15+11*widen+12*dial+33*eclipse;
            double height=5+12*widen+17*dial+11*eclipse+6*(ramp(t,84,109)-ramp(t,127,168))
                    +7*(ramp(t,480,518)-ramp(t,553,573));
            Vec3 eye=center.add(Math.sin(a)*r,height,Math.cos(a)*r+8);
            Vec3 aim=center.add(0,3.6+6*dial+21*eclipse-9*ramp(t,606,638),7-6*eclipse);
            // Track the horse that fires the first blue salvo. This shot is
            // confined to the automated stationary recording.
            double follow=ramp(t,83,122)-ramp(t,151,191);
            if(follow>0) {
                Vec3 body=Minecraft.getInstance().player.getBoundingBox().getCenter();
                Vec3 source=center.add(0,2,0);
                double best=Double.MAX_VALUE;
                int pick=0;
                for(int i=0;i<LastPatrol.COUNT;i++) {
                    double d=body.distanceTo(LastPatrol.muzzle(source,i,95));
                    if(d>=32 && Math.abs(d-48)<best) {
                        pick=i;
                        best=Math.abs(d-48);
                    }
                }
                double age=t-41;
                Vec3 port=LastPatrol.muzzle(source,pick,age);
                Vec3 radial=port.subtract(center).multiply(1,0,1).normalize();
                Vec3 behind=LastPatrol.heading(pick,age).scale(-9);
                eye=eye.lerp(port.add(radial.scale(12)).add(0,4,0).add(behind),follow);
                aim=aim.lerp(port.lerp(body,.14),follow);
            }
            // Follow the downward spray past the south face, then rise to
            // meet the patrol. This only moves the recording camera.
            double under=ramp(t,193,251)-ramp(t,349,413);
            if(under>0) {
                double slide=ramp(t,208,395);
                eye=eye.lerp(center.add(-13+26*slide,-16-6*Math.sin(Math.PI*slide),48),under);
                aim=aim.lerp(center.add(0,-6,9),under);
            }
            // Keep a fixed world anchor through removal of the actual entity.
            // Close on the buckling rider, then pull back with the nova front.
            if(collapse>0) {
                // Leave through the open south span, clear of the south-east turret.
                double orbit=.41-.08*collapse-.004*after;
                double distance=11.7+53*wave-9*ramp(after,61,94);
                Vec3 lens=center.add(distance*Math.sin(orbit),2.75+34*wave+6*ramp(after,16,25)*(1-ramp(after,25,38)),distance*Math.cos(orbit));
                eye=eye.lerp(lens,collapse);
                aim=aim.lerp(center.add(0,1.8+8*wave,0),collapse);
            }
            look(angles,eye,t>=42?aim:knight.getPosition(partial).add(0,2,0).lerp(aim,ramp(t,3,42)));
            return;
        }
        if(KnightRangeDemo.WARDS) {
            int id=WARDS[Math.min(5,paceIndex)];
            double age=observed+partial;
            boolean wide=id==104 || id==108;
            double radius=wide?31:id==411?12:18;
            Vec3 eye=center.add(Math.sin(age*.012)*.39*radius,wide?28:id==411?6:13,radius);
            look(angles,eye,center.add(0,wide?3:1.8,-1));
            return;
        }
        if(KnightRangeDemo.PACE) {
            int card=Math.min(5,paceIndex);
            double t=observed+partial;
            double near=card==3?1:card==4?.32:0;
            if(card==3 || card==4) {
                double blend=started==0?0:Math.min(1,Math.max(0,(t-started)/14));
                near*=blend*blend*(3-2*blend);
            }
            Vec3 eye=center.add(5+7*Math.sin(t*.015),30+7*Math.sin(t*.029),33+6*Math.cos(t*.024));
            if(card==2) {
                // The final two forks reach opposite edges. Keep both inside the frame,
                // then follow the dismount all the way through the five-second recovery.
                double age=started==0?0:t-started;
                double pan=Math.max(0,Math.min(1,(age-58)/32));
                double zoom=Math.max(0,Math.min(1,(age-132)/36));
                zoom=zoom*zoom*(3-2*zoom);
                Vec3 view=center.add(-3+pan*8,44,16);
                Vec3 subject=center.add(8*pan,0,8-8*pan);
                Vec3 rider=knight.getPosition(partial);
                // A moving target can pull the landing to the parapet. Shoot from the clear inside.
                Vec3 inward=center.subtract(rider).multiply(1,0,1);
                if(inward.lengthSqr()<25) inward=new Vec3(.5,0,1);
                Vec3 close=rider.add(inward.normalize().scale(10)).add(0,5,0);
                look(angles,view.lerp(close,zoom),subject.lerp(rider.add(0,1.35,0),zoom));
                return;
            }
            eye=eye.lerp(center.add(5,4,10),near);
            look(angles,eye,center.add(0,3.7-2.6*near,-1.5));
            return;
        }
        if(KnightRangeDemo.AIR) {
            look(angles,previousEye.lerp(airEye,partial),lastFocus.lerp(focus,partial));
            return;
        }
        if(KnightRangeDemo.TARGETS) {
            double t=observed+partial;
            double u=Math.min(1,Math.max(0,(t-14)/41));
            u=u*u*(3-2*u);
            look(angles,center.add(4+7*Math.sin(t*.019),4.1+u*(33+8*Math.cos(t*.025)),14+u*17),
                    center.add(2*(1-u),1+2*u,-2.1*u));
            return;
        }
        if(KnightRangeDemo.BARRAGE) {
            double t=observed+partial;
            // Vary elevation without turning the camera in the opposite direction to a moving row.
            double up=Math.min(1,Math.max(0,(t-18)/68));
            up=up*up*(3-2*up);
            double height=34+12*Math.cos((t-132)*.015);
            Vec3 eye=center.add(5+6*Math.sin(t*.009),4.8+height*up,14+up*(16-7*Math.cos((t-132)*.015)));
            look(angles,eye,center.add(2*(1-up),1.5+1.4*up,-1.2));
            return;
        }
        if(KnightRangeDemo.SHOW) {
            double t=observed+partial;
            double u=Math.max(0,Math.min(1,(t-19)/47));
            u=u*u*(3-2*u);
            double pivot=Math.sin(t*.013);
            double up=lastPhase==3?Math.min(1,Math.max(0,(t-phaseStart)/68)):0;
            up=up*up*(3-2*up);
            Vec3 eye=center.add(7+pivot*4,3.1+14*u+36*up,9+22*u-17*up);
            Vec3 target=center.add(3.2*(1-u),1.15+3.35*u,1-5*u+3*up);
            look(angles,eye,target);
            return;
        }
        if(flow) {
            // South of the open roof, between both parapets. Small lateral tracking keeps the
            // far arc and the blade in view without orbiting the camera with the rider.
            Vec3 tracked=lastFocus.lerp(focus,partial).subtract(center);
            Vec3 eye=center.add(3,26,40).add(tracked.multiply(.07,0,.07));
            // Give the lance extra headroom at the apex of the reversing bank.
            double lift=Math.max(0,tracked.y-16)*.24;
            Vec3 aim=center.add(0,3.25+lift,0).add(tracked.multiply(.23,.20,.17));
            aim=aim.lerp(center.add(tracked),detail(observed+partial)*.93);
            look(angles,eye,aim);
            return;
        }
        float t=knight.motionTime(knight.tickCount+partial);
        int move=MOVES[index];
        Vec3 p=knight.getPosition(partial);
        Vec3 normal=p.subtract(center).multiply(1,0,1).normalize();
        Vec3 forward=new Vec3(-normal.z,0,normal.x).scale(KnightOrbit.direction(move));
        Vec3 eye,aim;
        if(move==7 && t<56) {
            eye=p.add(normal.scale(-9)).add(forward.scale(5.5)).add(0,2.3,0);
            aim=p.add(0,1.55,0).subtract(forward.scale(1.25));
        } else if(move==14 && t>=60) {
            eye=center.add(11-.065*(t-60),4.1,11.45);
            aim=center.add(0,2.25,0);
        } else if(move==302 && t>=78) {
            eye=p.add(normal.scale(-8)).add(forward.scale(-6)).add(0,2.8,0);
            aim=p.add(0,1.5,0).add(forward.scale(1.4));
        } else {
            eye=switch(move) {
                case 14 -> center.add(11-.23*t,16,24);
                case 302 -> center.add(15-.08*t,15,29);
                default -> center.add(14-.30*(t-56),23,37);
            };
            aim=center.add(0,move==14?2.6:5.0,0);
        }
        look(angles,eye,aim);
    }
    private void look(ViewportEvent.ComputeCameraAngles angles,Vec3 eye,Vec3 aim) {
        Vec3 d=aim.subtract(eye);
        angles.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
        angles.setPitch((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
        try {
            if(position==null) {
                position=Camera.class.getDeclaredMethod("setPosition",Vec3.class);
                rotation=Camera.class.getDeclaredMethod("setRotation",float.class,float.class);
                position.setAccessible(true);
                rotation.setAccessible(true);
            }
            position.invoke(angles.getCamera(),eye);
            rotation.invoke(angles.getCamera(),angles.getYaw(),angles.getPitch());
        } catch(ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
    }
}
