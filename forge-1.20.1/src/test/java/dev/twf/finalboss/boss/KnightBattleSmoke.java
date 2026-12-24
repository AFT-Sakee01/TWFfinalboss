package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Explicit opt-in, test source set only. Never opens an existing world or sends commands to a remote server. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,value=Dist.CLIENT)
public final class KnightBattleSmoke {
    private static final boolean ENABLED = Boolean.getBoolean("twffinalboss.knightBattle");
    private static final boolean CASTLE = ENABLED && Boolean.getBoolean("twffinalboss.knightCastle");
    private static final boolean RANGE = CASTLE && Boolean.getBoolean("twffinalboss.knightRange");
    private static KnightRangeDemo range;
    static final boolean WORLD = CASTLE && Boolean.getBoolean("twffinalboss.knightWorld");
    static final boolean OTHER = CASTLE && !WORLD && Boolean.getBoolean("twffinalboss.knightOther");
    static final boolean VERDICT = CASTLE && !WORLD && Boolean.getBoolean("twffinalboss.knightVerdict");
    static final boolean FLIGHT = VERDICT || CASTLE && !WORLD && Boolean.getBoolean("twffinalboss.knightFlight");
    static final boolean PANORAMA = FLIGHT || OTHER || CASTLE && !WORLD && Boolean.getBoolean("twffinalboss.knightPanorama");
    static final boolean IMPACT = CASTLE && !WORLD && !PANORAMA && Boolean.getBoolean("twffinalboss.knightImpact");
    private static final boolean SHOWCASE = WORLD || PANORAMA || IMPACT || CASTLE && Boolean.getBoolean("twffinalboss.knightShowcase");
    private static volatile KnightShowcase showcase;
    private static volatile GarrisonClientSmoke garrison;
    private static volatile CastleRuinSmoke ruin;
    private static final ResourceKey<Level> TWILIGHT=ResourceKey.create(Registries.DIMENSION,tf("twilight_forest"));
    private enum Stage { MENU, LOAD, TRAVEL, RANGE, SHOW, GARRISON, RUIN, START, AIR, LAND, STOP, WAIT, DONE }
    private static Stage stage = Stage.MENU;
    private static long started;
    private static String world;
    private static Path directory;
    private static boolean pause, hidden, entered;
    private static int menus, stable, retries, elapsed, id=-1, spearFrames;
    private static Consumer<Fx.Frame> previous;
    private static volatile String failure;
    private static volatile BlockPos gazebo,deck;

    @SubscribeEvent
    public static void menu(ScreenEvent.Render.Post e) {
        if (!ENABLED || stage!=Stage.MENU || Minecraft.getInstance().getOverlay()!=null) return;
        if (e.getScreen() instanceof TitleScreen || e.getScreen() instanceof AccessibilityOnboardingScreen) menus++;
    }

    private static void create(Minecraft mc) {
        if (mc.level!=null || mc.getConnection()!=null || mc.getSingleplayerServer()!=null)
            throw new IllegalStateException("Battle smoke requires the main menu");
        world="twffinalboss-smoke-"+UUID.randomUUID();
        directory=mc.getLevelSource().getBaseDir().resolve(world).toAbsolutePath().normalize();
        if (!Files.notExists(directory)) throw new IllegalStateException("World path is not fresh");
        pause=mc.options.pauseOnLostFocus;
        hidden=mc.options.hideGui;
        mc.options.pauseOnLostFocus=false;
        mc.options.hideGui=false;
        stage=Stage.LOAD;
        GameRules rules=new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
        LevelSettings settings=new LevelSettings(world,GameType.CREATIVE,false,Difficulty.NORMAL,true,
                rules,WorldDataConfiguration.DEFAULT);
        LogUtils.getLogger().info("Knight battle creating temporary world {} castle={}",world,CASTLE);
        mc.createWorldOpenFlows().createFreshLevel(world,settings,new WorldOptions(824179,CASTLE,false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(CASTLE?WorldPresets.NORMAL:WorldPresets.FLAT).createWorldDimensions());
    }

    private static boolean ownWorld(Minecraft mc) {
        return ownWorld(mc.getSingleplayerServer());
    }

    static boolean ownWorld(MinecraftServer server) {
        return directory!=null && server!=null && world.equals(server.getWorldData().getLevelName())
                && directory.equals(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize());
    }

    private static ResourceLocation tf(String id) {
        return ResourceLocation.fromNamespaceAndPath("twilightforest",id);
    }

    private static void visitCastle(MinecraftServer server,ServerPlayer player) {
        var level=server.getLevel(TWILIGHT);
        if (level==null) throw new IllegalStateException("Castle smoke requires Twilight Forest");
        var castle=level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,tf("final_castle")));
        var result=level.getChunkSource().getGenerator().findNearestMapStructure(level,
                HolderSet.direct(castle),BlockPos.ZERO,100,false);
        if (result==null) throw new IllegalStateException("Cannot locate a natural final castle");
        var start=level.getChunkAt(result.getFirst()).getStartForStructure(castle.value());
        if (start==null || !start.isValid()) throw new IllegalStateException("Invalid castle at "+result.getFirst());
        for (var piece:start.getPieces()) {
            if (!tf("tffcbogaz").equals(BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType()))) continue;
            var box=piece.getBoundingBox();
            BlockPos roof=box.getCenter().atY(box.minY()-1).south(12);
            var stone=level.getBlockState(roof);
            if (!tf("violet_castle_rune_brick").equals(ForgeRegistries.BLOCKS.getKey(stone.getBlock()))
                    || stone.getCollisionShape(level,roof).isEmpty() || !level.isEmptyBlock(roof.above())
                    || !level.isEmptyBlock(roof.above(2)) || !level.isEmptyBlock(roof.above(3))) continue;
            BlockPos base=TowerArena.gazebo(level,box.getCenter().atY(box.maxY()));
            if (base==null) continue;
            deck=box.getCenter().atY(box.minY());
            LogUtils.getLogger().info("Knight battle natural castle {} gazebo {} deck {}, entry {}",result.getFirst(),base,deck,roof);
            player.teleportTo(level,roof.getX()+.5,roof.getY()+1,roof.getZ()+.5,180,-7);
            gazebo=base;
            return;
        }
        throw new IllegalStateException("Missing safe masonry roof at "+result.getFirst());
    }

    private static void castleStep(Minecraft mc,boolean travel) {
        var server=mc.getSingleplayerServer();
        UUID who=mc.player.getUUID();
        server.execute(() -> {
            try {
                var p=server.getPlayerList().getPlayer(who);
                if (!CASTLE || !ownWorld(server) || p==null || !p.isCreative() || !p.hasPermissions(2))
                    throw new IllegalStateException("Unexpected castle world or player");
                if (travel) {
                    visitCastle(server,p);
                    if (RANGE) KnightRangeDemo.equip(p);
                }
                else {
                    if (gazebo==null || !p.level().dimension().equals(TWILIGHT)
                            || !p.blockPosition().closerThan(deck,14) || TowerEvents.start(p,gazebo,1)!=1)
                        throw new IllegalStateException("Could not start at the natural gazebo");
                    LogUtils.getLogger().info("Knight battle started at natural gazebo {}",gazebo);
                }
            } catch (RuntimeException ex) {
                LogUtils.getLogger().error("Knight battle castle exception",ex);
                failure="Natural castle: "+ex;
            }
        });
    }

    static void send(Minecraft mc,String command) {
        if (mc.player==null || !ownWorld(mc) || !mc.player.hasPermissions(2))
            throw new IllegalStateException("Unexpected player or world");
        mc.player.connection.sendCommand(command);
        LogUtils.getLogger().info("Knight battle sent /{}",command);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (!ENABLED || stage==Stage.DONE || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (mc.level!=null && !ownWorld(mc)) {
            stage=Stage.DONE;
            LogUtils.getLogger().warn("Battle smoke cancelled outside its temporary world");
            return;
        }
        if (started==0) started=System.nanoTime();
        if (failure!=null || System.nanoTime()-started>(SHOWCASE?660:CASTLE?420:210)*1_000_000_000L) {
            if (failure==null) failure="Timeout in "+stage+" screen="+mc.screen;
            close(mc);
            return;
        }
        try {
            if (stage==Stage.MENU) {
                if (menus>=4 && mc.getOverlay()==null) create(mc);
                return;
            }
            if (mc.player==null || mc.level==null || mc.getOverlay()!=null) return;
            if (!ownWorld(mc)) throw new IllegalStateException("Unexpected save path");
            entered=true;
            if (mc.screen instanceof PauseScreen) mc.setScreen(null);
            if (Boolean.getBoolean("twffinalboss.armorCheck")) {
                if (dev.twf.finalboss.boss.armor.ArmorClientCheck.tick(mc)) close(mc);
                return;
            }
            if (CASTLE && stage!=Stage.LOAD && (gazebo==null || !mc.level.dimension().equals(TWILIGHT))) return;
            if (stage==Stage.RUIN) {
                ruin.view(mc);
                if (ruin.done) { ruin.finish(); close(mc); }
                return;
            }
            if (stage==Stage.RANGE) {
                if (range.tick(mc)) {
                    if (KnightRangeDemo.CHECK) close(mc);
                    else {
                        // The player now owns the session. Stop the smoke timer and all camera automation.
                        stage=Stage.DONE;
                        mc.options.pauseOnLostFocus=pause;
                        LogUtils.getLogger().info("Knight range ready for play at {}, demo={}",deck,KnightRangeDemo.DEMO);
                    }
                }
                return;
            }
            if (mc.screen!=null) return;
            if (stage==Stage.GARRISON) {
                if (garrison.tick(mc)) close(mc);
                return;
            }
            if (stage==Stage.SHOW) {
                if (showcase.tick(mc)) close(mc);
                return;
            }
            if (stage==Stage.LOAD || stage==Stage.TRAVEL) {
                if (mc.player.onGround() && mc.player.isCreative() && mc.player.hasPermissions(2)) stable++;
                else stable=0;
                if (stable<(stage==Stage.TRAVEL?60:24)) return;
                if (GarrisonClientSmoke.ENABLED && !CASTLE) {
                    garrison=new GarrisonClientSmoke(mc);
                    stage=Stage.GARRISON;
                    return;
                }
                if (CASTLE && stage==Stage.LOAD) {
                    stable=0;
                    stage=Stage.TRAVEL;
                    castleStep(mc,true);
                    return;
                }
                if (RANGE) {
                    // A pause during cross-dimension loading can return us to a portal.
                    // Only retry the test-world arrival before handing control to the player.
                    if (!mc.player.blockPosition().closerThan(deck,13) && retries++==0) {
                        stable=0;
                        LogUtils.getLogger().warn("Retrying castle entry from {}",mc.player.position());
                        castleStep(mc,true);
                        return;
                    }
                    range=new KnightRangeDemo(mc,deck);
                    stage=Stage.RANGE;
                    return;
                }
                if (SHOWCASE) {
                    showcase=new KnightShowcase(mc,gazebo);
                    stage=Stage.SHOW;
                    return;
                }
                if (CASTLE && "1".equals(System.getenv("TWF_RUIN_CHECK"))) {
                    ruin=new CastleRuinSmoke(mc.player.getUUID(),gazebo,deck);
                    stage=Stage.RUIN;
                    return;
                }
                previous=Fx.receive;
                Fx.receive=frame -> {
                    previous.accept(frame);
                    if (frame.paths().stream().anyMatch(s -> s.kind()==Fx.Cue.VOLLEY)) spearFrames++;
                };
                if (CASTLE) castleStep(mc,false);
                else {
                    send(mc,"time set midnight");
                    send(mc,"twfboss test 1");
                }
                stage=Stage.START;
                return;
            }
            if (stage==Stage.STOP) {
                send(mc,"twfboss stop");
                stage=Stage.WAIT;
                elapsed=0;
                return;
            }
            if (stage==Stage.WAIT) {
                if (mc.level.getEntity(id)==null && ++elapsed>6) close(mc);
                return;
            }
            if (id<0) {
                var entities=mc.level.getEntitiesOfClass(ApocalypseKnight.class,mc.player.getBoundingBox().inflate(64));
                if (entities.size()!=1) return;
                id=entities.get(0).getId();
            }
            if (!(mc.level.getEntity(id) instanceof ApocalypseKnight boss))
                throw new IllegalStateException("Knight disappeared in "+stage);
            // Assembly and the opening descent are airborne before the first landing.
            if (stage==Stage.START && (boss.waitingInRift() || boss.ritual()==1 && boss.flying())) return;
            if (stage==Stage.START && boss.flying()) throw new IllegalStateException("Missed opening");
            if (stage==Stage.AIR && !boss.flying() && elapsed>0)
                throw new IllegalStateException("Missed in-flight telegraph");
            if (boss.flying()) {
                // Face the northern wall, keeping both its lanes and the airborne rider in frame.
                mc.player.setYRot(180);
                mc.player.setXRot(-3);
            } else mc.player.lookAt(Anchor.EYES,boss.getBoundingBox().getCenter().add(0,stage==Stage.START?.49:0,0));
            if ((stage==Stage.AIR)==boss.flying()) elapsed++;
        } catch (RuntimeException | IOException ex) {
            LogUtils.getLogger().error("Knight battle client exception",ex);
            failure=stage+": "+ex;
        }
    }

    @SubscribeEvent
    public static void rangeFrame(TickEvent.RenderTickEvent e) {
        if(stage==Stage.RUIN && e.phase==TickEvent.Phase.END && failure==null && ownWorld(Minecraft.getInstance())) {
            try { ruin.frame(Minecraft.getInstance()); }
            catch(IOException ex) { failure="Ruin film: "+ex; }
            return;
        }
        if (stage!=Stage.RANGE || !KnightRangeDemo.CHECK || e.phase!=TickEvent.Phase.END || failure!=null) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null || mc.getOverlay()!=null || !ownWorld(mc)) return;
        try {
            range.frame(mc);
        } catch (RuntimeException | IOException ex) {
            failure="Range capture: "+ex;
        }
    }

    @SubscribeEvent
    public static void timer(TickEvent.ServerTickEvent e) {
        var check=ruin;
        if (check!=null && failure==null && !check.done && e.phase==TickEvent.Phase.END && ownWorld(e.getServer())) {
            try { check.tick(e.getServer()); }
            catch (RuntimeException ex) {
                LogUtils.getLogger().error("Castle ruin check failed",ex);
                failure="Castle ruin: "+ex;
            }
        }
        var shots=garrison;
        if (shots!=null && e.phase==TickEvent.Phase.END) shots.serverTick(e.getServer());
        var session=showcase;
        if (session!=null && e.phase==TickEvent.Phase.END) session.serverTick(e.getServer());
    }

    @SubscribeEvent
    public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent event) {
        if (stage==Stage.RANGE && range!=null && KnightRangeDemo.ORBIT) range.sound(event.getSound());
    }

    @SubscribeEvent
    public static void panorama(ViewportEvent e) {
        if (stage==Stage.GARRISON && e instanceof ViewportEvent.ComputeFov fov) fov.setFOV(39);
        if (stage==Stage.RANGE && range!=null && KnightRangeDemo.ORBIT) range.viewport(e);
        if ((PANORAMA || WORLD) && stage==Stage.SHOW && showcase!=null && ownWorld(Minecraft.getInstance()))
            showcase.viewport(e);
    }

    @SubscribeEvent
    public static void view(RenderLevelStageEvent e) {
        if (stage==Stage.GARRISON && e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            try { garrison.frame(Minecraft.getInstance()); }
            catch (IOException ex) { failure="Garrison capture: "+ex; }
        }
        if (stage==Stage.SHOW && e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL)
            showcase.frame(Minecraft.getInstance(),e.getPartialTick());
    }

    @SubscribeEvent
    public static void capture(RenderGuiEvent.Post e) {
        if (stage==Stage.SHOW) {
            showcase.hud(Minecraft.getInstance(),e.getGuiGraphics());
            return;
        }
        if (!ENABLED || failure!=null || id<0 || stage==Stage.DONE) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.screen!=null || mc.getOverlay()!=null || !ownWorld(mc)
                || CASTLE && !mc.level.dimension().equals(TWILIGHT)
                || !(mc.level.getEntity(id) instanceof ApocalypseKnight boss)) return;
        int n=switch(stage) {
            case START -> elapsed>=(KnightRite.ARRIVAL-KnightRite.LAND)/2 && !boss.flying()?1:0;
            case AIR -> elapsed>=12 && spearFrames>0 && boss.flying()?2:0;
            case LAND -> elapsed>=12 && !boss.flying()?3:0;
            default -> 0;
        };
        if (n==0) return;
        try {
            e.getGuiGraphics().flush();
            var file=mc.gameDirectory.toPath().resolve("battle"+n+".png");
            try (var pic=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { pic.writeToFile(file.toFile()); }
            LogUtils.getLogger().info("Knight battle saved {} flying={} warning frames={}",file,boss.flying(),spearFrames);
            stage=n==1?Stage.AIR:n==2?Stage.LAND:Stage.STOP;
            elapsed=0;
        } catch (IOException ex) {
            failure="Screenshot failed: "+ex;
        }
    }

    private static void close(Minecraft mc) {
        stage=Stage.DONE;
        ruin=null;
        garrison=null;
        if (showcase!=null) {
            var session=showcase;
            showcase=null;
            try { session.close(); }
            catch (Exception ex) { failure="Showcase output: "+ex; }
        }
        if (previous!=null) Fx.receive=previous;
        if (world!=null) {
            mc.options.pauseOnLostFocus=pause;
            mc.options.hideGui=hidden;
        }
        boolean ours=entered && ownWorld(mc);
        if (ours && mc.level!=null) {
            mc.level.disconnect();
            mc.clearLevel(new TitleScreen());
        }
        // Only remove this invocation's random, initially nonexistent save once the server has closed it.
        if (ours && mc.getSingleplayerServer()==null && !Files.isSymbolicLink(directory)
                && directory.equals(mc.getLevelSource().getBaseDir().resolve(world).toAbsolutePath().normalize())) {
            try (var access=mc.getLevelSource().createAccess(world)) {
                access.deleteLevel();
            } catch (IOException ex) {
                LogUtils.getLogger().warn("Temporary test world left at {}",directory,ex);
            }
        }
        if (failure==null) LogUtils.getLogger().info("Knight battle smoke passed");
        else LogUtils.getLogger().error("Knight battle smoke failed: {}",failure);
        mc.stop();
    }
}
