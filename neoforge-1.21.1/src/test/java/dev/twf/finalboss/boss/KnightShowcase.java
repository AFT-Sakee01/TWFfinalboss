package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.KnightBattleSmoke.IMPACT;
import static dev.twf.finalboss.boss.KnightBattleSmoke.PANORAMA;
import static dev.twf.finalboss.boss.KnightBattleSmoke.WORLD;
import static dev.twf.finalboss.boss.KnightBattleSmoke.OTHER;
import static dev.twf.finalboss.boss.KnightBattleSmoke.FLIGHT;
import static dev.twf.finalboss.boss.KnightBattleSmoke.VERDICT;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Only created by the disposable castle smoke run. Game ticks, geometry and visuals are unmodified. */
final class KnightShowcase implements AutoCloseable {
    private static final boolean CUT=WORLD || PANORAMA || IMPACT;
    private static final int[] SKILLS=VERDICT ? new int[]{104} : FLIGHT ? new int[]{1,101,107} : WORLD ? new int[]{203,207,200,201,202,204,205,206}
            : OTHER ? new int[]{3,11,14,16,301,306,203,207}
            : PANORAMA ? new int[]{7,107,1,104,18,108,305}
            : IMPACT ? new int[]{1,104,7,18} : new int[]{1,5,18,108,203,305};
    private static final int[] IN=VERDICT ? new int[]{17} : FLIGHT ? new int[]{0,0,0} : WORLD ? new int[]{0,0,30,30,30,30,30,30}
            : OTHER ? new int[]{0,0,0,0,0,0,0,0}
            : PANORAMA ? new int[]{0,0,0,0,0,0,49} : new int[]{0,0,0,75};
    private static final int[] OUT=VERDICT ? new int[]{113} : FLIGHT ? new int[]{105,133,125} : WORLD ? new int[]{177,177,117,117,117,117,117,117}
            : OTHER ? new int[]{120,77,74,86,153,204,117,177}
            : PANORAMA ? new int[]{128,146,97,64,130,99,181} : new int[]{99,59,86,139};
    private static final int[] FULL={3,12,22,30,38,47,54,62,69,76,82,90,96,100,105,111,117,122,130,139,145,152,159,164,171,175};
    private static final int[] WAVE={31,39,46,54,61,69,76,82,90,96,100,104,110,115};
    private static final int[][] STILLS=VERDICT ? new int[][]{{20,26,30,36,45,49,55,60,65,68,69,70,71,72,73,74,75,78,84,87,88,89,90,91,92,93,94,96,98,102,107,110}} : FLIGHT ? new int[][]{
                {6,18,28,37,41,47,54,60,64,69,72,76,79,82,85,88,91,94,97,99,101,103},
                {10,17,19,24,30,34,39,46,49,59,65,68,77,83,90,97,103,107,111,115,119,123,127,129,131},
                {6,12,17,23,29,39,44,50,54,62,68,75,84,96,106,119,122}}
            : WORLD ? new int[][]{FULL,FULL,WAVE,WAVE,WAVE,WAVE,WAVE,WAVE}
            : OTHER ? new int[][]{
        {4,12,20,26,33,39,44,51,55,69,82,90,96,102,108,111,116},
        {3,9,15,24,31,43,54,62,71,74},
        {3,5,8,10,14,18,21,26,31,38,44,51,66},
        {3,7,12,18,26,33,42,49,59,65,70,76,81},
        {6,15,22,25,28,31,34,54,64,68,72,75,79,94,116,124,128,132,136,141,147},
        {4,13,19,25,29,34,43,47,51,58,64,76,82,95,100,109,116,127,132,140,151,155,161,168,177,186,196},WAVE,FULL
    }
            : PANORAMA ? new int[][]{
        {3,9,14,19,23,26,33,40,48,54,58,68,75,82,87,91,101,112,119,123},
        {4,10,18,23,26,36,46,54,57,66,74,83,88,91,98,106,116,119,124,134,139,143},
        {5,15,23,32,39,44,49,54,58,62,65,68,70,73,76,82,92},
        {2,4,7,10,12,15,17,19,20,21,23,26,29,33,37,42,48,54,62},
        {4,9,11,13,21,31,38,41,43,55,66,70,71,74,77,79,85,95,99,105,109,112,115,118,121,128},
        {4,8,10,14,19,25,30,35,40,44,48,50,55,60,67,70,76,83,88,90,94},
        {52,61,74,80,92,97,103,109,118,122,129,136,148,155,166,172,177}
    } : IMPACT ? new int[][]{
        {5,15,27,40,46,51,56,58,60,62,64,66,67,68,69,70,71,73,74,75,76,78,84,94},
        {2,4,7,10,11,14,16,18,19,20,21,23,26,30,34,40,47,54},
        {4,13,18,21,23,24,25,27,30,36,45,50,54,56,57,59,62,66,72,82},
        {76,85,95,101,105,107,109,110,112,115,120,128,135}
    } : new int[][]{
        {-48,-12,10,26,38,45,52,57,61,64},
        {-12,1,7,10,12,13,14,15,16,17,18},
        {-12,4,7,10,11,12,13,14,15,16,33,40,41,43,67,70,71,72,73,74,78,83,90,94,96,101,105,107,109,111},
        {-12,5,10,15,20,30,38,42,50,56,60,66,70,75,82,87,90},
        {-12,12,42,68,80,92,100,104,110,115,134,149,158,163,170},
        {-12,14,32,48,61,73,80,87,95,101,109,117,123,134,145}
    };
    private static final int[] HUD=VERDICT ? new int[]{70} : FLIGHT ? new int[]{77,103,18} : WORLD ? new int[]{76,145,69,76,82,82,90,76}
            : OTHER ? new int[]{39,31,56,33,72,51,76,145}
            : PANORAMA ? new int[]{48,83,58,26,35,80,114}
            : IMPACT ? new int[]{56,21,57,202} : new int[]{26,14,34,78,92,95};
    private final boolean recording=CUT || Boolean.getBoolean("twffinalboss.knightRecord");
    private Method cameraPosition,cameraRotation;
    private final CameraType previousCamera;
    private final Path output;
    private final BlockPos gazebo;
    private final KnightWorldShot remote;
    private volatile boolean stopped;
    private final MinecraftServer server;
    private final UUID owner;
    private final BufferedWriter manifest;
    private final ThreadPoolExecutor writer;
    private volatile String failure;
    // The integrated server publishes a single immutable snapshot to the render thread.
    private record View(int id,int skill,int tick,int landed,Vec3 center) {}
    private volatile View view;
    private ApocalypseKnight knight; // server thread only
    private KnightTrialShot trial;
    private int skill, last, landed;
    private int scene, nextStill, delay, frames, count, total, lastShot, hudTick;
    private boolean waiting, launched, landShot;
    private long firstFrame, lastFrame;
    private String extra;

    KnightShowcase(Minecraft mc,BlockPos gazebo) throws IOException {
        this.gazebo=gazebo;
        remote=WORLD?new KnightWorldShot(gazebo):null;
        server=mc.getSingleplayerServer();
        owner=mc.player.getUUID();
        output=mc.gameDirectory.toPath().resolve(VERDICT?"showcase-verdict":FLIGHT?"showcase-flight":WORLD?"showcase-world":OTHER?"showcase-other":
                PANORAMA?"showcase-panorama":IMPACT?"showcase-impact":"showcase");
        Files.createDirectories(output);
        if (recording) {
            Files.createDirectories(output.resolve("movie"));
            manifest=Files.newBufferedWriter(output.resolve("movie/frames.csv"));
            manifest.write("file,skill,cast_tick,partial,world_tick,source_ms\n");
        } else manifest=null;
        // The queue bounds native pixel memory even when recording faster than the disk can flush.
        writer=new ThreadPoolExecutor(3,3,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(6),r -> {
            var t=new Thread(r,"Knight screenshot encoder"); t.setDaemon(true); return t;
        },new ThreadPoolExecutor.CallerRunsPolicy());
        previousCamera=mc.options.getCameraType();
        if (WORLD || IMPACT) mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    private void start(int requested) {
        try {
            var p=server.getPlayerList().getPlayer(owner);
            if (!KnightBattleSmoke.ownWorld(server) || p==null || !p.isCreative() || !p.hasPermissions(2)
                    || !p.level().dimension().location().toString().equals("twilightforest:twilight_forest"))
                throw new IllegalStateException("Failed to open castle encounter "+requested);
            if (WORLD) {
                knight=remote.start(p,requested,scene);
                stopped=false;
            } else {
                if (!p.blockPosition().closerThan(gazebo,21) || TowerEvents.start(p,gazebo,requested)!=1)
                    throw new IllegalStateException("Failed to open castle encounter "+requested);
                var found=p.serverLevel().getEntitiesOfClass(ApocalypseKnight.class,new AABB(gazebo).inflate(60),
                        k->k.team().contains(p));
                if (found.size()!=1) throw new IllegalStateException("Expected a single active knight");
                knight=found.get(0);
                if(VERDICT) trial=new KnightTrialShot(knight,p);
                if (OTHER && requested==207) knight.rotation.phase=3;
            }
            skill=requested;
            last=-1;
            landed=-1;
            LogUtils.getLogger().info("Knight showcase started skill {} at {}",skill,knight.center());
        } catch (RuntimeException e) {
            failure=e.toString();
        }
    }

    private void position(ServerPlayer p) {
        Vec3 offset=OTHER ? switch (skill) {
            case 11 -> new Vec3(2.1,0,3.35);
            case 14 -> new Vec3(-4,0,5);
            case 306 -> new Vec3(-1,0,1);
            case 203,207 -> new Vec3(-1.2,0,8.1);
            default -> new Vec3(.35,0,2.45);
        } : PANORAMA ? switch (skill) {
            case 7,107 -> new Vec3(.8,0,1.7);
            case 1 -> new Vec3(-5,0,4.5);
            case 101 -> new Vec3(-5,0,5);
            case 104 -> VERDICT ? new Vec3(-4,0,-1) : new Vec3(.7,0,-3.3);
            case 18 -> new Vec3(-5,0,6.9);
            default -> new Vec3(-7,0,8);
        } : IMPACT ? switch (skill) {
            case 1 -> new Vec3(-9.85,3.35,1.8);
            case 104 -> new Vec3(.7,0,-3.3);
            case 7 -> new Vec3(-4.6,0,-4.7);
            default -> new Vec3(-1.8,0,8.6);
        } : switch (skill) {
            case 5 -> new Vec3(1.9,0,3.35);
            case 203 -> new Vec3(-1.3,0,8.6);
            case 18 -> new Vec3(.45,0,7.3);
            case 108 -> new Vec3(-5.5,0,8.4);
            case 305 -> new Vec3(-2.1,3.35,8.8);
            default -> new Vec3(-1.7,0,7.8);
        };
        if (!PANORAMA && skill==305 || IMPACT && skill==1) {
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
        }
        TowerArena.move(p,knight.center().add(offset),180);
    }

    void serverTick(MinecraftServer s) {
        if (s!=server || knight==null) return;
        if (knight.isRemoved()) {
            if(trial!=null) { trial.close();trial=null; }
            if (WORLD) failure="Remote knight disappeared during "+skill;
            knight=null;
            return;
        }
        if (skill==5 && landed>=20) return;
        if (knight.countdown>0) {
            if (!WORLD && knight.countdown==28) position(knight.focus());
            last=-knight.countdown;
        } else if (knight.cast!=null) {
            // Preserve the reference shots by visual frame during the accelerated opening.
            last=knight.cast instanceof EchoCast echo?echo.frame(echo.t-1):knight.cast.t-1;
        } else if (skill==5 && last>=0) {
            // The sweep chains directly into the next move with no landing recovery.
            landed=20;
            last++;
        } else if (knight.recovery>0) {
            landed++;
            if (IMPACT && skill==1 && landed==17) {
                var p=knight.focus();
                p.getAbilities().flying=false;
                p.onUpdateAbilities();
            }
            last++;
        }
        if (trial!=null) {
            if(last==5) TowerArena.move(knight.focus(),knight.center().add(-8,0,7),180);
            if(!trial.step(last)) failure="Flight verdict did not resolve in its expected window";
        }
        view=new View(knight.getId(),skill,last,landed,knight.center());
    }

    private static double ease(double tick,double start,double end) {
        double u=Mth.clamp((tick-start)/(end-start),0,1);
        return u*u*(3-2*u);
    }

    private static boolean aerial(int id) { return FLIGHT || (OTHER?id!=11 && id!=203:id==107 || id==1 || id==18 || id==305); }

    // Forge fires this after Camera.setup and before frustum extraction. The next setup resets the camera.
    // Only the client view leaves the arena. Player movement, targeting and collision still use the roof.
    void viewport(ViewportEvent event) {
        View v=view;
        if (v==null || !launched || waiting || failure!=null || v.skill()!=SKILLS[scene]
                || v.tick()<-14 || event.getCamera().getEntity()!=Minecraft.getInstance().player) return;
        int id=v.skill();
        if (event instanceof ViewportEvent.ComputeFov fov && fov.usedConfiguredFov()) {
            fov.setFOV(VERDICT?58:FLIGHT?76:WORLD?87:switch (id) { case 1 -> 92; case 7,107,18 -> 85; case 3,11,16,301,306 -> 87; default -> 79; });
        }
        if (!(event instanceof ViewportEvent.ComputeCameraAngles angles) || !aerial(id)) return;
        double t=v.tick()+event.getPartialTick();
        double pan=id==101?ease(t,11,58):ease(t,32,79);
        Vec3 offset=switch (id) {
            case 3 -> new Vec3(-5+10*ease(t,20,83),10,20);
            case 14 -> new Vec3(12-23*ease(t,8,68),26,32);
            case 16 -> new Vec3(-6+10*ease(t,8,82),11,20);
            case 301 -> new Vec3(-9+13*ease(t,26,136),11,18);
            case 207 -> new Vec3(-10+20*ease(t,6,157),9+4*ease(t,40,102),21);
            case 306 -> new Vec3(-11+18*ease(t,36,180),11,18);
            case 107 -> new Vec3(-2+4*ease(t,0,136),20,38);
            case 18 -> new Vec3(15-7*ease(t,0,122),14,24+4*ease(t,0,122));
            case 305 -> new Vec3(-12+23*ease(t,74,166),14+5*ease(t,68,156),25);
            // Start wide enough for both wings, then track the spear tips from the west.
            default -> new Vec3(-7-8*pan,10-2*pan,21-9*pan);
        };
        if (FLIGHT) offset=switch (id) {
            case 104 -> new Vec3(4-5*ease(t,20,107),4.9-1.3*ease(t,27,90),13-3*ease(t,30,97));
            case 1 -> new Vec3(-13-4*pan,7+6*pan,14-10*pan+17*ease(t,67,100));
            case 101 -> new Vec3(11+6*pan-32*ease(t,73,126),25-5*pan,31-17*pan);
            default -> new Vec3(-9+18*ease(t,0,110),24,41);
        };
        try {
            if (cameraPosition==null) {
                cameraPosition=Camera.class.getDeclaredMethod("setPosition",Vec3.class);
                cameraPosition.setAccessible(true);
            }
            cameraPosition.invoke(event.getCamera(),v.center().add(offset));
        } catch (ReflectiveOperationException | RuntimeException e) {
            failure="Cannot set test camera: "+e;
            return;
        }
        if (FLIGHT) {
            Vec3 aim=switch(id) {
                case 104 -> new Vec3(0,2.15+.68*ease(t,40,65),0);
                case 1 -> new Vec3(0,2.4,-6+Math.min(52,SpearFlight.advance(10,SpearFlight.clock(SpearFlight.OPENING,t-40))*.9));
                case 101 -> new Vec3(-44*ease(t,84,126),2,0);
                default -> new Vec3(0,9,0);
            };
            Vec3 d=aim.subtract(offset);
            angles.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
            angles.setPitch((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
            // Forge updates only yaw and pitch on this event. Keep the view vectors used by
            // particle culling and billboards in step with the tracking shot as it turns around.
            try {
                if (cameraRotation==null) {
                    cameraRotation=Camera.class.getDeclaredMethod("setRotation",float.class,float.class);
                    cameraRotation.setAccessible(true);
                }
                cameraRotation.invoke(event.getCamera(),angles.getYaw(),angles.getPitch());
            } catch (ReflectiveOperationException | RuntimeException e) {
                failure="Cannot aim test camera: "+e;
            }
        } else if (id==1) {
            angles.setYaw((float)(186+61*pan));
            angles.setPitch((float)(12+10*pan));
        } else {
            angles.setYaw((float)(180-Math.toDegrees(Math.atan2(offset.x,offset.z))));
            angles.setPitch(switch(id) {
                case 207 -> 11; case 107 -> 24; case 305 -> 17; case 14 -> 23; case 3,16 -> 9; case 301,306 -> 15; default -> 21;
            });
        }
    }

    private void panoramaCamera(Minecraft mc,View v) {
        if(VERDICT) { mc.player.setYRot(218); mc.player.setXRot(0); return; }
        int t=v.tick();
        var p=mc.player;
        switch (v.skill()) {
            case 203 -> {
                p.setYRot((float)(181+18*ease(t,12,65)-40*ease(t,65,108)));
                p.setXRot((float)(-38+18*ease(t,8,52)+30*ease(t,72,102)));
                if (t>=55 && t<=77) sidestep(mc,90,.21);
            }
            case 3 -> {
                if (t>=5 && t<=23) sidestep(mc,180,.23);
                p.setYRot(180);
            }
            case 11 -> {
                p.setYRot((float)(163+10*ease(t,9,64)));
                p.setXRot((float)(-4-13*ease(t,3,28)+9*ease(t,49,72)));
            }
            case 301 -> {
                if (t>=2 && t<=18) sidestep(mc,90,.24);
                if (t>=48 && t<=63) sidestep(mc,180,.24);
                p.setYRot(180);
            }
            case 306 -> {
                if (t>=3 && t<=25) sidestep(mc,90,.21);
                if (t>=56 && t<=78) sidestep(mc,180,.21);
                if (t>=109 && t<=131) sidestep(mc,270,.21);
                p.setYRot(180);
            }
            case 7,107 -> {
                // Evade all three locks. The last move also clears both connecting segments.
                if (t>=1 && t<=21) sidestep(mc,123,.24);
                if (t>=33 && t<=53) sidestep(mc,234,.23);
                if (t>=65 && t<=85) sidestep(mc,294,.23);
                p.setYRot((float)(161-19*ease(t,1,24)+32*ease(t,31,58)+31*ease(t,63,88)));
                p.setXRot((float)(-34+20*ease(t,4,26)-8*ease(t,32,45)+9*ease(t,48,61)
                        -9*ease(t,62,75)+28*ease(t,78,104)));
            }
            case 104 -> {
                impactCamera(mc,v);
                if (t>=22) {
                    p.setYRot((float)(135+90*ease(t,22,50)));
                    p.setXRot((float)(2-16*ease(t,22,44)));
                }
            }
            case 108 -> {
                // Build each solar charge on the move, then brace for both lunar strikes.
                if (t>=0 && t<=50 && p.onGround())
                    p.setDeltaMovement(.17,p.getDeltaMovement().y,0);
                mc.options.keyShift.setDown(t>=51 && t<=90);
                p.setYRot((float)(199+24*ease(t,7,38)+41*ease(t,57,89)));
                p.setXRot((float)(-18-6*ease(t,10,41)+4*ease(t,55,89)));
            }
            default -> { p.setYRot(180); p.setXRot(0); }
        }
    }

    private void impactCamera(Minecraft mc,View v) {
        var p=mc.player;
        int t=v.tick();
        double yaw,pitch;
        switch (v.skill()) {
            case 1 -> {
                // Fly just above the west parapet to keep both the tips and the trailing filaments in shot.
                yaw=207+90*ease(t,30,78);
                pitch=-6+23*ease(t,6,45);
            }
            case 104 -> {
                // Step diagonally out of both arms of the cross after the ground lock.
                if (t>=5 && t<=20) sidestep(mc,135,.26);
                yaw=135;
                pitch=-61+7*ease(t,5,12)+56*ease(t,13,21);
            }
            case 7 -> {
                // Retreat along two different headings so the first shaft stays in the edge of the frame.
                if (t>=1 && t<=21) sidestep(mc,123,.255);
                if (t>=33 && t<=53) sidestep(mc,164,.255);
                yaw=123+41*ease(t,27,49);
                pitch=-62+67*ease(t,17,26)-60*ease(t,32,45)+60*ease(t,49,58);
            }
            case 18 -> {
                yaw=192;
                pitch=-58+59*ease(t,99,111);
            }
            default -> throw new IllegalStateException("Unknown impact shot "+v.skill());
        }
        // Keep the previous tick's rotation so partial-tick rendering interpolates the camera turn.
        p.setYRot((float)yaw);
        p.setXRot((float)pitch);
    }

    private static void sidestep(Minecraft mc,double yaw,double speed) {
        var p=mc.player;
        if (!p.onGround()) return;
        double a=Math.toRadians(yaw);
        p.setDeltaMovement(Math.sin(a)*speed,p.getDeltaMovement().y,-Math.cos(a)*speed);
    }

    private void worldCamera(Minecraft mc,View v) {
        int t=v.tick();
        // Face the actual portal at onset. Pan through the distant front, then over the local attack.
        double side=scene%2==0?1:-1;
        double yaw=KnightWorldShot.heading(v.skill())+side*(16*ease(t,12,58)-22*ease(t,63,102)
                +18*ease(t,120,158));
        double pitch=-12-14*ease(t,7,54)+22*ease(t,68,103)-20*ease(t,117,142)+18*ease(t,146,169);
        mc.player.setYRot((float)yaw);
        mc.player.setXRot((float)pitch);
    }

    private void stopRemote(boolean lastScene) {
        server.execute(()->{
            try {
                knight=null;
                remote.stop(lastScene);
                stopped=true;
            } catch (RuntimeException ex) {
                failure="Remote cleanup: "+ex;
            }
        });
    }

    boolean tick(Minecraft mc) {
        if (failure!=null) throw new IllegalStateException(failure);
        if (waiting) {
            if (WORLD ? !stopped || EchoClient.active()
                    : mc.level.getEntity(view.id())!=null || scene<SKILLS.length-1 && !mc.player.onGround()) return false;
            if (++delay<12) return false;
            if (count==0 || !landShot) throw new IllegalStateException("Missing showcase frames for "+SKILLS[scene]);
            if (++scene==SKILLS.length) return true;
            waiting=launched=landShot=false;
            delay=nextStill=count=0;
            view=null;
        }
        if (!launched) {
            int requested=SKILLS[scene];
            if (PANORAMA) mc.options.setCameraType(aerial(requested)?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
            launched=true;
            lastShot=Integer.MIN_VALUE;
            hudTick=HUD[scene];
            server.execute(()->start(requested));
            return false;
        }
        var v=view;
        if (v==null) return false;
        if (WORLD) {
            if (v.tick()<-45) mc.gui.getChat().clearMessages(false);
            worldCamera(mc,v);
            if (v.tick()>=OUT[scene]) {
                waiting=true;
                stopRemote(scene==SKILLS.length-1);
            }
            return false;
        }
        if (!(mc.level.getEntity(v.id()) instanceof ApocalypseKnight boss)) return false;
        if (v.tick()<-45) mc.gui.getChat().clearMessages(false);
        // Keep the camera on the departing tips until a frame of the empty sky was written.
        // A slow capture can skip several ticks between the last still and the intended cut.
        if (CUT ? v.tick()>=OUT[scene] && (!FLIGHT || landShot || v.tick()>OUT[scene]+12) : v.landed()>=20) {
            if (v.skill()==5) landShot=lastShot>=12;
            if (PANORAMA && v.skill()==108) mc.options.keyShift.setDown(false);
            mc.player.connection.sendCommand("twfboss stop");
            waiting=true;
            return false;
        }
        if (CUT) {
            if (PANORAMA) panoramaCamera(mc,v);
            else impactCamera(mc,v);
            return false;
        }
        // Keep the real first-person eye height. The final spiral is filmed in normal creative flight.
        Vec3 c=v.center(), eye=mc.player.getEyePosition();
        int t=v.tick();
        Vec3 point;
        if (t<0 || v.landed()>3) {
            point=boss.getBoundingBox().getCenter().add(0,.44,0);
        } else {
            point=switch(v.skill()) {
                case 5 -> c.add(0,2.37,-3);
                case 203 -> c.add(0,.72+5.26*Mth.clamp((32-t)/21.,0.,1.),0);
                case 18 -> {
                    // Follow the first charge side-on, then tilt up to the true rider gathering overhead.
                    double pan=Mth.clamp((14-t)/6.0,0,1);
                    double up=Mth.clamp((t-76)/18.0,0,1);
                    double fall=Mth.clamp((t-94)/15.0,0,1);
                    yield c.add(-7*pan,2.02+19*up*(1-fall*fall),0);
                }
                case 108 -> {
                    double shift=Math.max(0,Math.min(1,(t-12)/40.0));
                    yield c.add(shift*4.7,3.25,-8+shift*4.8);
                }
                case 305 -> c.add(0,1.52,-1.55);
                default -> c.add(0,2.8,-8.3);
            };
        }
        Vec3 d=point.subtract(eye);
        float yaw=(float)(180+Math.toDegrees(Math.atan2(d.x,-d.z)));
        float pitch=(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance()));
        mc.player.yRotO=yaw;
        mc.player.xRotO=pitch;
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        return false;
    }

    void frame(Minecraft mc,float partial) {
        extra=null;
        View v=view;
        if (failure!=null || !launched || waiting || v==null || v.skill()!=SKILLS[scene]
                || mc.level==null || mc.player==null || mc.screen!=null || mc.getOverlay()!=null
                || mc.getSingleplayerServer()!=server || !KnightBattleSmoke.ownWorld(mc.getSingleplayerServer())
                || !mc.level.dimension().location().toString().equals("twilightforest:twilight_forest")) return;
        ApocalypseKnight boss=mc.level.getEntity(v.id()) instanceof ApocalypseKnight k?k:null;
        int t=v.tick();
        if (CUT ? t<IN[scene] || t>OUT[scene]+(FLIGHT?12:0) : t<0 && (t< -53 || t>=-28 && t< -15)) return;
        if (WORLD) {
            if (mc.player.distanceToSqr(v.center())<120*120 || !mc.level.hasChunkAt(mc.player.blockPosition())) return;
            var echo=EchoClient.storm();
            if (echo==null || echo.rift()==null || 200+echo.pattern().ordinal()!=v.skill()) return;
            if (echo.front().finalPhase()!=((scene&1)!=0)) {
                failure="Incorrect echo phase for "+v.skill();
                return;
            }
        } else if (boss==null) return;
        String still=null;
        boolean choose=false;
        if (t!=lastShot && nextStill<STILLS[scene].length && t>=STILLS[scene][nextStill]) {
            while(nextStill<STILLS[scene].length && t>=STILLS[scene][nextStill]) nextStill++;
            choose=true;
        }
        if (!CUT && v.landed()>=9 && !landShot && !boss.flying()) {
            landShot=true;
            choose=true;
        }
        if (choose) {
            String key=(t<0?"intro-":"")+String.format(Locale.ROOT,"%03d",Math.abs(t));
            still="showcase-"+v.skill()+"-"+key+".png";
            if (t>=hudTick || scene==0 && t< -28) {
                extra=still.replace(".png","-hud.png");
                if (t>=hudTick) hudTick=Integer.MAX_VALUE;
            }
            count++;
            total++;
            lastShot=t;
        }
        long now=System.nanoTime();
        boolean intro=!FLIGHT && v.skill()==1 && t< -28;
        boolean movie=recording && frames<(WORLD || OTHER?3500:2200) && (intro || t>=-14) && now-lastFrame>=31_000_000L;
        if (!movie && still==null) return;
        try {
            String file=null;
            if (movie) {
                if (frames==0) firstFrame=now;
                lastFrame=now;
                file=String.format(Locale.ROOT,"frame-%05d.png",frames++);
                manifest.write(String.format(Locale.ROOT,"%s,%d,%d,%.4f,%d,%.3f%n",
                        file,v.skill(),t,partial,mc.level.getGameTime(),(now-firstFrame)/1e6));
                if (CUT && t>=OUT[scene]-(FLIGHT?1:5)) landShot=true;
            }
            save(mc,still,file);
        } catch (IOException | RuntimeException ex) {
            failure=ex.toString();
        }
    }

    void hud(Minecraft mc,GuiGraphics gui) {
        if (extra==null) return;
        try {
            gui.flush();
            save(mc,extra,null);
        } catch (RuntimeException e) {
            failure=e.toString();
        }
        extra=null;
    }

    private void save(Minecraft mc,String still,String movie) {
        NativeImage image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        writer.execute(()->{
            try (image) {
                if (still!=null) image.writeToFile(output.resolve(still));
                if (movie!=null) image.writeToFile(output.resolve("movie").resolve(movie));
            } catch (IOException | RuntimeException ex) {
                failure=ex.toString();
            }
        });
    }

    @Override public void close() throws Exception {
        if (WORLD && scene<SKILLS.length && KnightBattleSmoke.ownWorld(server)) stopRemote(true);
        if (PANORAMA && skill==108) Minecraft.getInstance().options.keyShift.setDown(false);
        if (CUT) Minecraft.getInstance().options.setCameraType(previousCamera);
        writer.shutdown();
        if (manifest!=null) manifest.close();
        if (!writer.awaitTermination(45,TimeUnit.SECONDS)) throw new IOException("Screenshot queue timed out");
        if (failure!=null) throw new IOException(failure);
        LogUtils.getLogger().info("Knight showcase completed {} stills and {} recorded frames",total,frames);
    }
}
