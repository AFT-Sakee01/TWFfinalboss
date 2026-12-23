package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Test-client only. The smoke harness owns the fresh save, travel and teardown. */
final class KnightRangeDemo {
    static final boolean DEMO = Boolean.getBoolean("twffinalboss.knightDemo");
    static final boolean PILOT = Boolean.getBoolean("twffinalboss.knightPilot");
    private int pilotTick, pilotShot;
    private BlockPos display;
    static final boolean BARRAGE=Boolean.getBoolean("twffinalboss.knightBarrage");
    static final boolean TARGETS=Boolean.getBoolean("twffinalboss.knightTargets");
    static final boolean FINALE=Boolean.getBoolean("twffinalboss.knightFinale");
    static final boolean WARDS=Boolean.getBoolean("twffinalboss.knightWardCheck");
    static final boolean PACE=Boolean.getBoolean("twffinalboss.knightPace");
    static final boolean AIR=Boolean.getBoolean("twffinalboss.knightAir");
    static final boolean SHOW=PACE || AIR || TARGETS || BARRAGE || Boolean.getBoolean("twffinalboss.knightShow");
    static final boolean CHECK = Boolean.getBoolean("twffinalboss.knightRangeCheck");
    static final boolean ORBIT=CHECK && !DEMO && Boolean.getBoolean("twffinalboss.knightOrbitCheck");
    private static final boolean FLOW=ORBIT && Boolean.getBoolean("twffinalboss.knightFlowCheck");
    static final boolean CADENCE=FLOW && Boolean.getBoolean("twffinalboss.knightCadenceCheck");
    static final boolean RITUAL=FLOW && FINALE && Boolean.getBoolean("twffinalboss.ritualFilm");
    private final OrbitCapture capture=ORBIT?new OrbitCapture(FLOW):null;
    private final CastleArtCheck art=CHECK && !ORBIT && Boolean.getBoolean("twffinalboss.castleArtCheck")
            ?new CastleArtCheck():null;
    private enum Step { ENTER, AIM, SHOT, OPEN, MENU, START, DRILL, FREE, LEAVE }
    private Step step = Step.ENTER;
    private final Vec3 home, center;
    private int id = -1, ticks;
    private boolean captured,shot,freeShot,volleyLane;
    private float hp;
    private static final boolean RECORD=FLOW || CHECK && Boolean.getBoolean("twffinalboss.knightRecord");
    private ThreadPoolExecutor encoder;
    private Path film;
    private long lastFrame;
    private int frames,returned,outro;
    private volatile String failure;

    static void equip(ServerPlayer player) {
        if (!KnightBattleSmoke.ownWorld(player.getServer()) || !player.isCreative())
            throw new IllegalStateException("Unexpected range test player");
        var inventory = player.getInventory();
        for (int i = 0; i < TwfFinalBoss.RELICS.size(); i++)
            inventory.setItem(i, new ItemStack(TwfFinalBoss.RELICS.get(i).get()));
        // The first right-click should already fire. Further magazines use the ordinary reload.
        var crossbow=inventory.getItem(3);
        crossbow.getOrCreateTag().putInt("StormBolts",3);
        net.minecraft.world.item.CrossbowItem.setCharged(crossbow,true);
        inventory.setItem(8, ItemStack.EMPTY);
        inventory.selected = 8;
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
        player.connection.send(new ClientboundSetCarriedItemPacket(8));
    }

    KnightRangeDemo(Minecraft mc, BlockPos deck) {
        home = mc.player.position();
        center = Vec3.atBottomCenterOf(deck);
        if (home.distanceToSqr(center) > 169 || !mc.player.isCreative())
            throw new IllegalStateException("Missing creative player on the castle roof, target "+center+" reached "+home);
        var inventory = mc.player.getInventory();
        for (int i = 0; i < TwfFinalBoss.RELICS.size(); i++) {
            if (!inventory.getItem(i).is(TwfFinalBoss.RELICS.get(i).get()))
                throw new IllegalStateException("Missing relic in hotbar slot " + i);
        }
        inventory.selected = 8;
        if (!inventory.getSelected().isEmpty()) throw new IllegalStateException("Expected empty main hand");
        String demoCommand=Boolean.getBoolean("twffinalboss.knightOrbit")?"twfboss orbit":"twfboss demo";
        KnightBattleSmoke.send(mc,RITUAL || CADENCE?"twfboss demo":FINALE?"twfboss finale":WARDS?"twfboss targets 411":PACE?"twfboss targets 104":AIR?"twfboss show 4":TARGETS?"twfboss targets 302":BARRAGE?"twfboss barrage":SHOW?"twfboss show 1":FLOW?"twfboss orbit":DEMO?demoCommand:"twfboss range");
    }

    private void next(Step target) {
        step = target;
        ticks = 0;
    }

    boolean tick(Minecraft mc) {
        var stats = RangeClient.stats;
        if (++ticks > (PILOT ? 720 : AIR ? 4600 : SHOW ? 2600 : FLOW ? 1600 : 600))
            throw new IllegalStateException("Range timed out in " + step + " screen=" + mc.screen + " stats=" + stats);
        if (step == Step.LEAVE) {
            if(PILOT) {
                if(stats!=null || mc.level.getEntity(id)!=null) return false;
                if(DemoPilot.active()) throw new IllegalStateException("Pilot active on exit");
                LogUtils.getLogger().info("Knight range check passed, pilot modes and exit");
                return true;
            }
            if(FINALE && capture!=null) capture.land(mc,home);
            if(CADENCE && ticks==10) LogUtils.getLogger().info("After cadence test owner {} start {} grounded {} entity {}",
                    mc.player.position(),home,mc.player.onGround(),mc.level.getEntity(id));
            // A rider can physically brush past the observer during the melee pass.
            double tolerance=CADENCE?4:FLOW?.01:1;
            if (stats != null || mc.screen != null || mc.level.getEntity(id) != null
                    || !mc.player.onGround() || mc.player.position().distanceToSqr(ORBIT?home:center.add(-2,0,18)) > tolerance) return false;
            if(encoder!=null) {
                encoder.shutdown();
                try {
                    if(!encoder.awaitTermination(30,TimeUnit.SECONDS)) throw new IllegalStateException("Range film timeout");
                } catch(InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                if(failure!=null) throw new IllegalStateException(failure);
                LogUtils.getLogger().info("Knight range film {} frames at {}",frames,film);
            }
            LogUtils.getLogger().info("Knight range check passed, free exit at {}", mc.player.position());
            return true;
        }
        if (stats == null) {
            if(FINALE && CHECK && id>=0) {
                if(outro==0) {
                    if(RITUAL || ticks<610 || ticks>740 || frames<50) throw new IllegalStateException("Unexpected ending: "+ticks);
                    LogUtils.getLogger().info("Knight finale survived to natural conclusion after {} client ticks",ticks);
                }
                // Removal closes the range, but the last packet owns a longer visual tail.
                capture.outro(mc,outro++);
                if(outro<96) return false;
                next(Step.LEAVE);
            }
            return false;
        }
        if (!stats.control() || stats.players() != 1) throw new IllegalStateException("Missing range host rights");
        if (!(mc.level.getEntity(stats.entity()) instanceof ApocalypseKnight boss)) return false;
        if(art!=null && !art.done()) {
            if(mc.screen==null && mc.player.onGround() && ticks>=20) art.tick(mc,boss,center);
            return false;
        }
        if(ORBIT) {
            id=stats.entity();
            if(capture.advance(mc,boss,stats,ticks)) {
                if(FLOW && frames==0) throw new IllegalStateException("No continuous orbit frames captured");
                next(Step.LEAVE);
                KnightBattleSmoke.send(mc,"twfboss range leave");
            }
            return false;
        }
        if(DEMO) {
            if(stats.state()!=(SHOW?RangeStats.SHOW:RangeStats.DEMO)) throw new IllegalStateException("Missing demo mode");
            mc.gui.getChat().clearMessages(false);
            mc.getToasts().clear();
            if(PILOT) {
                if(pilotTick==0) DemoPilot.start();
                if(!DemoPilot.active()) throw new IllegalStateException("Pilot could not attach "+stats);
                if(CHECK) {
                    id=stats.entity();
                    pilotCheck(mc,boss,stats,++pilotTick);
                    return false;
                }
            }
            return true;
        }
        switch (step) {
            case ENTER -> {
                if (mc.screen != null || !mc.player.onGround()) break;
                if (boss.position().distanceToSqr(center.add(0, 0, -3)) > 1 || stats.state() != RangeStats.IDLE)
                    throw new IllegalStateException("Dummy is not on the natural roof");
                id = stats.entity();
                mc.gui.getChat().clearMessages(false);
                mc.getToasts().clear();
                mc.player.lookAt(Anchor.EYES, boss.getBoundingBox().getCenter().add(0, .4, 0));
                if (ticks >= 24 && !CHECK) {
                    mc.player.getInventory().selected=3;
                    return true;
                }
            }
            case AIM -> {
                mc.player.getInventory().selected=3;
                if(ticks>=22) {
                    mc.gameMode.useItem(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND);
                    next(Step.SHOT);
                }
            }
            case SHOT -> {
                if(mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
                if(shot && ticks>=(RECORD?28:10)) {
                    LogUtils.getLogger().info("Knight range crossbow registered {} hit(s), {} damage, {} DPS",stats.hits(),stats.damage(),stats.dps());
                    next(Step.OPEN);
                }
            }
            case OPEN -> {
                mc.player.getInventory().selected=8;
                KeyMapping.click(RangeClient.OPEN.getKey());
                next(Step.MENU);
            }
            case START -> {
                if (!(mc.screen instanceof RangeScreen menu))
                    throw new IllegalStateException("Range menu closed before selection");
                menu.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                next(Step.DRILL);
            }
            case DRILL -> {
                if (stats.drill() == 0) break;
                if (stats.drill() != 1 || stats.loop() || stats.round() != 1)
                    throw new IllegalStateException("Enter did not select a single volley: " + stats);
                if (stats.state() == RangeStats.CAST) {
                    // The middle lane is always open. Deliberately exercise a solid
                    // rack between x=0 and x=9.6 in the temporary smoke world.
                    if(!volleyLane && CHECK && KnightBattleSmoke.ownWorld(mc.getSingleplayerServer())) {
                        volleyLane=true;
                        var server=mc.getSingleplayerServer();
                        var uuid=mc.player.getUUID();
                        server.execute(()->{
                            var p=server.getPlayerList().getPlayer(uuid);
                            var owner=p==null?null:TowerEvents.current(p);
                            if(owner!=null && p.isCreative() && owner.range!=null && !owner.demo())
                                p.connection.teleport(center.x+4.8,center.y,center.z+3,180,-6);
                        });
                    }
                    mc.player.setYRot(180);
                    mc.player.setXRot(-6);
                }
                if (stats.state() == RangeStats.DONE && (!RECORD || ++returned>=20)) {
                    if (!captured || stats.taken() < 1 || stats.loss() <= 0)
                        throw new IllegalStateException("Missing volley or virtual hit: " + stats);
                    LogUtils.getLogger().info("Knight range volley registered {} hit(s), {} damage", stats.taken(), stats.loss());
                    // Deliberately change the observer's pose before switching to the free battle.
                    mc.player.setYRot(172);
                    mc.player.setXRot(-11);
                    KnightBattleSmoke.send(mc, "twfboss demo");
                    next(Step.FREE);
                }
            }
            case FREE -> {
                if(stats.state()!=RangeStats.DEMO) break;
                if(ticks<20) hp=boss.getMaxHealth();
                if(ticks==25) {
                    // Test-only observer move outside the old fight bounds. No motion in interactive mode.
                    var server=mc.getSingleplayerServer();
                    if(KnightBattleSmoke.ownWorld(server)) {
                        var uuid=mc.player.getUUID();
                        server.execute(()->{
                            var p=server.getPlayerList().getPlayer(uuid);
                            if(p!=null && p.isCreative() && TowerEvents.current(p)!=null && TowerEvents.current(p).demo())
                                p.connection.teleport(center.x-2,center.y,center.z+18,186,-11);
                        });
                    }
                }
                if(ticks>=114 && freeShot) {
                    if(!(boss.getHealth()<hp) || Math.abs(mc.player.getXRot()+11)>.1 ||
                            Math.abs(net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()-186))>.1 ||
                            mc.player.position().distanceToSqr(center.add(-2,0,18))>.1)
                        throw new IllegalStateException("Free demo moved the observer or did not drain health: "+mc.player.position());
                    LogUtils.getLogger().info("Knight free demo passed at {}, yaw {} pitch {}, HP {} to {}",
                            mc.player.position(),mc.player.getYRot(),mc.player.getXRot(),hp,boss.getHealth());
                    KnightBattleSmoke.send(mc, "twfboss range leave");
                    next(Step.LEAVE);
                }
            }
            default -> { }
        }
        return false;
    }

    private void pilotCheck(Minecraft mc,ApocalypseKnight boss,RangeStats stats,int t) {
        if(t==70) {
            if(!DemoPilot.automatic() || mc.player.distanceToSqr(home)<4)
                throw new IllegalStateException("No automatic movement");
            KeyMapping.click(DemoPilot.CAMERA.getKey());
        }
        if(t==80 && !mc.options.getCameraType().isFirstPerson()) throw new IllegalStateException("First person");
        if(t==90 || t==115) KeyMapping.click(DemoPilot.CONTROL.getKey());
        if(t==100 && DemoPilot.automatic()) throw new IllegalStateException("Manual takeover");
        if(t==120) KeyMapping.click(DemoPilot.CAMERA.getKey());
        if(t==140 && (!DemoPilot.automatic() || mc.options.getCameraType().isFirstPerson()))
            throw new IllegalStateException("Automatic return");
        if(t==92) display=BlockPos.containing(mc.player.position().add(.6,0,1.8));
        if(t>92 && t<110) mc.player.lookAt(Anchor.EYES,Vec3.atCenterOf(display));
        if(t==92 || t==110 || t==240 || t==380 || t==475) {
            var server=mc.getSingleplayerServer();
            var uuid=mc.player.getUUID();
            if(!KnightBattleSmoke.ownWorld(server)) throw new IllegalStateException("Wrong save");
            server.execute(()->{
                var p=server.getPlayerList().getPlayer(uuid);
                if(p==null || !KnightBattleSmoke.ownWorld(server)) return;
                var live=TowerEvents.current(p);
                if(live==null || !live.demo() || live.getId()!=id || !live.range.owns(p)) return;
                if(t==92 || t==110) {
                    var level=p.serverLevel();
                    var trophy=KnightRegistry.TROPHY_BLOCK.get();
                    if(t==92 && level.isEmptyBlock(display)) level.setBlockAndUpdate(display,trophy.defaultBlockState());
                    if(t==110 && level.getBlockState(display).is(trophy)) level.removeBlock(display,false);
                    return;
                }
                if(t==475) live.beginFinale();
                else {
                    live.resetTarget();
                    int phase=t==240?3:4;
                    live.rotation.enter(phase);
                    live.setHealth(live.getMaxHealth()*Rotation.threshold(phase));
                }
            });
        }
        if(t%60==0) LogUtils.getLogger().info("Pilot check {} phase {} position {} hits {}",t,stats.timer(),mc.player.position(),stats.taken());
        if(t==345 && (!mc.player.getAbilities().flying || mc.player.getY()<center.y+2)) throw new IllegalStateException("No flight");
        // Check the actual upward view only in the automated disposable world.
        if(t==556) {
            KeyMapping.click(DemoPilot.CONTROL.getKey());
            KeyMapping.click(DemoPilot.CAMERA.getKey());
        }
        if(t>=560 && t<666) {
            mc.player.setXRot(t<646?-90:-34);
            mc.player.setYRot(t<586 || t>=626?0:180);
        }
        if(t==93 || t==604) mc.options.hideGui=true;
        if(t==109 || t==663) mc.options.hideGui=false;
        if(t==667) {
            if(stats.timer()!=6 || pilotShot<10) throw new IllegalStateException("Incomplete pilot playback");
            next(Step.LEAVE);
            KnightBattleSmoke.send(mc,"twfboss range leave");
        }
    }

    void viewport(net.minecraftforge.client.event.ViewportEvent event) {
        if(capture!=null && step!=Step.LEAVE) capture.viewport(event,center);
    }
    void sound(net.minecraft.client.resources.sounds.SoundInstance sound) { capture.sound(sound); }

    // RenderTick.END sees both the complete HUD and the later Screen pass in the main target.
    void frame(Minecraft mc) throws IOException {
        if(art!=null && !art.done()) { art.frame(mc); return; }
        var stats = RangeClient.stats;
        if(FINALE && RECORD && id>=0 && stats==null && step!=Step.LEAVE) { record(mc); return; }
        if (stats == null || stats.entity() != id) return;
        if(PILOT && CHECK) {
            if(pilotShot<10 && pilotTick>=new int[]{50,104,170,333,548,582,597,617,637,657}[pilotShot]) save(mc,"pilot-"+(++pilotShot)+".png");
            return;
        }
        if(ORBIT) {
            if(step!=Step.LEAVE && capture.frame(mc,stats) && RECORD) record(mc);
            return;
        }
        if (RECORD && step!=Step.LEAVE && (step!=Step.ENTER || ticks>=10)) record(mc);
        if (step == Step.ENTER && ticks >= 30 && mc.screen == null) {
            save(mc, "range.png");
            next(Step.AIM);
        } else if (step == Step.SHOT && stats.hits()>0 && stats.last()>0 && stats.dps()>0 && ticks>=8 && !shot) {
            save(mc,"shot.png");
            shot=true;
        } else if (step == Step.MENU && ticks >= (RECORD?43:6) && mc.screen instanceof RangeScreen) {
            save(mc, "menu.png");
            next(Step.START);
        } else if (step == Step.DRILL && !captured && mc.screen == null && stats.state() == RangeStats.CAST
                && stats.drill() == 1 && stats.timer() >= 45) {
            save(mc, "practice.png");
            captured = true;
        } else if(step==Step.FREE && ticks>=85 && !freeShot) {
            save(mc,"free.png");
            freeShot=true;
        }
    }

    private void record(Minecraft mc) throws IOException {
        long now=System.nanoTime()/1_000_000;
        // The continuous demo includes recovery and flight between casts. Its end is a
        // gameplay event, not the short montage's fixed frame budget.
        if(now-lastFrame<32 || !FLOW && frames>=(ORBIT?1300:600)) return;
        if(encoder==null) {
            if(FLOW) capture.firstFrame(mc,now);
            film=Files.createTempDirectory(mc.gameDirectory.toPath(),"range-film-");
            encoder=new ThreadPoolExecutor(3,3,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(6),r -> {
                var t=new Thread(r,"Range recording"); t.setDaemon(true); return t;
            },new ThreadPoolExecutor.CallerRunsPolicy());
        }
        lastFrame=now;
        frames++;
        var out=film.resolve(now+".png");
        var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        encoder.execute(()->{
            try(image) { image.writeToFile(out); }
            catch(IOException | RuntimeException ex) { failure=ex.toString(); }
        });
    }

    static void save(Minecraft mc, String name) throws IOException {
        var file = mc.gameDirectory.toPath().resolve(name);
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(file.toFile());
        }
        LogUtils.getLogger().info("Knight range saved {}", file);
    }
}
