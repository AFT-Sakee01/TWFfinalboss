package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec3;

/** TWF_RUIN_CHECK=1 with -PknightBattle -PknightCastle. Runs only in KnightBattleSmoke's disposable save.
 * This is a lifecycle test. Resistance isolates the fixture from combat and the boss enters its finale directly. */
final class CastleRuinSmoke {
    private static final ResourceKey<Structure> CASTLE=ResourceKey.create(Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath("twilightforest","final_castle"));
    private final UUID id;
    private final BlockPos gazebo,roof;
    private BlockPos marker;
    private final Map<BlockPos,BlockState> samples=new HashMap<>();
    private final Map<BlockPos,BlockState> fields=new HashMap<>();
    private final Map<String,Map<BlockPos,BlockState>> foundations=new java.util.LinkedHashMap<>();
    private ApocalypseKnight knight;
    private int attempts,previousAge,settled;
    private boolean interrupted;
    volatile boolean done;
    private static final boolean FILM=Boolean.getBoolean("twffinalboss.knightRecord");
    private volatile int frameAge=-100;
    private Vec3 startLook,finishLook,bearing;
    private static final int CHEST=120, PAN=200;

    CastleRuinSmoke(UUID id,BlockPos gazebo,BlockPos roof) {
        this.id=id;
        this.gazebo=gazebo;
        this.roof=roof;
    }

    private static void check(boolean ok,String message) {
        if(!ok) throw new IllegalStateException(message);
    }

    private static boolean brick(BlockState state) {
        var key=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return key.getNamespace().equals("twilightforest") && key.getPath().contains("castle")
                && key.getPath().endsWith("brick");
    }
    private void sampleBase(ServerLevel level,String name,BoundingBox box,int y0,int y1) {
        var keep=new HashMap<BlockPos,BlockState>();
        for(var pos:BlockPos.betweenClosed(box.minX(),y0,box.minZ(),box.maxX(),y1,box.maxZ())) {
            if(pos.equals(marker)) continue;
            var state=level.getBlockState(pos);
            if(brick(state)) keep.put(pos.immutable(),state);
        }
        check(keep.size()>=12,"Insufficient original bricks at "+name);
        foundations.put(name,keep);
    }

    private void forceSamples(ServerLevel level,boolean force) {
        var chunks=new java.util.HashSet<ChunkPos>();
        samples.keySet().forEach(pos->chunks.add(new ChunkPos(pos)));
        fields.keySet().forEach(pos->chunks.add(new ChunkPos(pos)));
        foundations.values().forEach(group->group.keySet().forEach(pos->chunks.add(new ChunkPos(pos))));
        chunks.forEach(c->level.setChunkForced(c.x,c.z,force));
    }

    private void sample(ServerLevel level) {
        // Embed a foreign block in a ground-level partition, on solid stone even after the roof falls.
        for(var pos:BlockPos.betweenClosed(roof.offset(-19,-41,-19),roof.offset(19,-41,19))) {
            var state=level.getBlockState(pos);
            if(!CastleRuin.material(state) || !level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)) continue;
            marker=pos.immutable();
            if(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_force_field")) break;
        }
        check(marker!=null,"Missing interior wall");
        level.setBlock(marker,Blocks.DIAMOND_BLOCK.defaultBlockState(),CastleRuin.FLAGS);
        for(int x=-24;x<=24;x+=3) for(int z=-24;z<=24;z+=3) {
            BlockPos pos=roof.offset(x,-1,z);
            var state=level.getBlockState(pos);
            if(brick(state)) samples.put(pos,state);
        }
        int nearby=samples.size();
        var start=level.structureManager().getStructureWithPieceAt(gazebo.below(),CASTLE);
        int corner=0;
        int underground=0;
        for(var piece:start.getPieces()) {
            var box=piece.getBoundingBox();
            var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if(key==null) continue;
            if(key.getPath().equals("tffcmain") || key.getPath().startsWith("tffcdun") && underground<3) {
                int before=fields.size();
                for(var pos:BlockPos.betweenClosed(box.minX(),box.minY(),box.minZ(),box.maxX(),box.maxY(),box.maxZ())) {
                    var state=level.getBlockState(pos);
                    var block=BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if(block.getNamespace().equals("twilightforest") &&
                            (block.getPath().endsWith("_force_field") || block.getPath().endsWith("_castle_door")))
                        fields.put(pos.immutable(),state);
                }
                if(box.maxY()<roof.getY()-42 && fields.size()>before) underground++;
            }
            if(key.getPath().equals("tffcmain"))
                sampleBase(level,"court",box,box.minY(),box.minY());
            if(key.getPath().equals("tffcstto") || key.getPath().equals("tffclato"))
                sampleBase(level,"corner"+(++corner),box,box.minY()+2,box.minY()+5);
            if(!key.getPath().equals("tffcbelto")) continue;
            sampleBase(level,"bell",box,box.minY()+2,box.minY()+5);
            for(var pos:BlockPos.betweenClosed(box.minX(),box.maxY()-5,box.minZ(),box.maxX(),box.maxY(),box.maxZ())) {
                var state=level.getBlockState(pos);
                if(brick(state)) samples.put(pos.immutable(),state);
                if(samples.size()>=nearby+64) break;
            }
        }
        check(nearby>100 && samples.size()>nearby && corner==4 && foundations.containsKey("court"),
                "Need roof, main court, four corners and outlying bell tower samples");
        // Treat the remote tower as observed throughout. Otherwise a check could itself load
        // an unvisited wing and inspect it before the first pending-removal tick can run.
        forceSamples(level,true);
        check(underground>0 && fields.keySet().stream().anyMatch(p->p.getY()>roof.getY()-42),"No sealed test rooms");
        LogUtils.getLogger().info("Castle ruin samples: {} roof, {} bell tower",nearby,samples.size()-nearby);
    }

    private void begin(ServerPlayer player) {
        player.setOnGround(true);
        check(TowerEvents.start(player,gazebo,0)==1,"Natural challenge refused");
        knight=TowerEvents.current(player);
        check(knight!=null && knight.arena.natural,"Not on the natural tower");
        knight.arena.checkpoint(true);
        knight.countdown=0;
        knight.rotation.enter(5);
        knight.beginFinale();
        attempts++;
        if(FILM && attempts==2) {
            Vec3 main=knight.center(),bell=knight.arena.landmarks.bell();
            if(bell==null) bell=main.add(80,0,0);
            Vec3 axis=bell.subtract(main).multiply(1,0,1).normalize();
            bearing=axis;
            Vec3 camera=main.add(axis.z*74,59,-axis.x*74).add(axis.scale(26));
            camera=knight.arena.flight.clamp(camera,4);
            startLook=main.lerp(bell,.55).add(0,8,0);
            finishLook=main.add(0,-10,0);
            TowerArena.relocate(player,camera);
            LogUtils.getLogger().info("Castle film camera {} bell {}",camera,bell);
        }
        previousAge=knight.finaleAge();
        check(previousAge==-40,"Wrong return duration");
    }

    void tick(MinecraftServer server) {
        var p=server.getPlayerList().getPlayer(id);
        check(p!=null && p.isAlive(),"Lost smoke player");
        var level=p.serverLevel();
        if(knight==null) {
            check(p.isCreative() && p.blockPosition().closerThan(roof,14),"Unexpected starting location");
            sample(level);
            server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(),
                    "advancement grant @s through twilightforest:progress_troll");
            p.setGameMode(GameType.SURVIVAL);
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,6000,4,false,false));
            if(FILM) p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,6000,0,false,false));
            begin(p);
            return;
        }
        if(interrupted) {
            if(CastleRuin.repairing(level,roof)) return;
            check(!CastleRuin.spent(level,roof) && knight.arena.hasCheckpoint(),"Abort consumed the tower");
            samples.forEach((pos,state)->check(level.getBlockState(pos)==state,"Repair missed "+pos));
            fields.forEach((pos,state)->check(level.getBlockState(pos)==state,"Failed to restore field at "+pos));
            foundations.values().forEach(group->group.forEach((pos,state)->
                    check(level.getBlockState(pos)==state,"Repair missed lower wall at "+pos)));
            check(level.getBlockState(marker).is(Blocks.DIAMOND_BLOCK),"Repair overwrote player block");
            LogUtils.getLogger().info("Castle ruin recovery passed");
            interrupted=false;
            TowerArena.move(p,Vec3.atBottomCenterOf(roof.south(12)),180);
            begin(p);
            return;
        }
        if(knight.inFinale()) {
            int age=knight.finaleAge();
            if(FILM && attempts==2) frameAge=age;
            check(age==previousAge+1,"Skipped survival tick "+previousAge+" -> "+age);
            previousAge=age;
            check(!CastleRuin.spent(level,roof) && knight.arena.lootChest==null,"Victory settled early at "+age);
            if(age>=0 && (age%100==0 || age==599)) {
                long gone=samples.keySet().stream().filter(level::isEmptyBlock).count();
                LogUtils.getLogger().info("Castle ruin attempt={} age={} air={}/{}",attempts,age,gone,samples.size());
                if(age==0) check(gone==0,"Fortress lost blocks during the return");
                if(age==599) check(gone>0,"No actual destruction during 600 survival ticks");
            }
            if(attempts==1 && age==480) {
                check(fields.keySet().stream().anyMatch(pos->pos.getY()<roof.getY()-45 && level.isEmptyBlock(pos)),
                        "Underground barrier never collapsed");
                knight.discard();
                check(knight.arena.lootChest==null && !TowerEvents.inFight(p),"Abort gave reward or leaked fight");
                interrupted=true;
            }
            return;
        }
        check(attempts==2 && previousAge==599 && !knight.isAlive(),"Finale ended before the last bullet");
        check(CastleRuin.spent(level,roof) && !knight.arena.hasCheckpoint(),"Winning failed to retire tower");
        int elapsed=settled++;
        if(FILM) frameAge=600+elapsed;
        if(elapsed<CHEST) return; // Includes old reseal timer and the vanilla death animation.
        if(elapsed==CHEST) {
            verifyVictory(p);
            if(FILM) {
                p.setGameMode(GameType.CREATIVE);
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
            }
        }
        if(FILM && elapsed<CHEST+PAN) {
            // Look back over the same saved ruins, without changing blocks or time of day.
            double u=pan(elapsed-CHEST);
            var across=new Vec3(bearing.z,0,-bearing.x);
            var camera=Vec3.atBottomCenterOf(roof).add(across.scale(62-29*u))
                    .add(bearing.scale(-21+35*u)).add(0,37-27*u,0);
            check(level.noCollision(p,p.getBoundingBox().move(camera.subtract(p.position()))),"Obstructed panorama at "+camera);
            // Every teleport also carries an orientation. Send the actual shot direction so
            // an interpolated frame cannot flash the player's old yaw between client ticks.
            var direction=target(u).subtract(camera.add(0,p.getEyeHeight(),0));
            p.setYRot((float)Math.toDegrees(Math.atan2(-direction.x,direction.z)));
            p.setXRot((float)-Math.toDegrees(Math.atan2(direction.y,direction.horizontalDistance())));
            TowerArena.relocate(p,camera);
            return;
        }
        if(FILM) p.setGameMode(GameType.SURVIVAL);
        forceSamples(level,false);
        checkOtherCastle(p);
        LogUtils.getLogger().info("Castle ruin check passed: repair, 600 ticks, victory, safe chest {}, persistent retirement, alternate castle",knight.arena.lootChest);
        done=true;
    }

    private void verifyVictory(ServerPlayer p) {
        var level=p.serverLevel();
        check(!TowerEvents.inFight(p) && !p.getAbilities().mayfly && level.noCollision(p,p.getBoundingBox())
                && !level.noCollision(p,p.getBoundingBox().move(0,-.1,0)),"Unsafe return to "+p.position());
        var chest=knight.arena.lootChest;
        check(chest!=null && KnightLoot.isReward(level,chest) && level.isEmptyBlock(chest.above())
                && level.getBlockState(chest.below()).isFaceSturdy(level,chest.below(),Direction.UP)
                && Math.abs(chest.getY()-(roof.getY()-41))<=1
                && p.position().distanceTo(Vec3.atCenterOf(chest))<8,"Inaccessible victory chest "+chest);
        check(level.getBlockState(marker).is(Blocks.DIAMOND_BLOCK),"Victory overwrote player block");
        for(var pos:fields.keySet()) {
            var path=BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath();
            check(!path.endsWith("_force_field") && !path.endsWith("_castle_door"),"Field survived at "+pos);
        }
        LogUtils.getLogger().info("Castle clearance passed: {} barrier and door samples, {} underground, restored on wipe and removed on victory",
                fields.size(),fields.keySet().stream().filter(pos->pos.getY()<roof.getY()-42).count());
        for(var pos:samples.keySet()) check(!brick(level.getBlockState(pos)),"Surviving roof masonry at "+pos);
        foundations.forEach((name,group)->{
            long kept=group.keySet().stream().filter(pos->brick(level.getBlockState(pos))).count();
            LogUtils.getLogger().info("Castle ruin retained {} masonry {}/{}",name,kept,group.size());
            check(kept*2>=group.size(),"Lost lower masonry at "+name);
        });
        check(level.isEmptyBlock(gazebo.below()),"Restored gazebo on a ruined castle");
        check(CastleRuin.load(CastleRuin.get(level).save(new CompoundTag())).contains(roof),"Missing save record");
        check(TowerEvents.start(p,gazebo,0)==0 && TowerEvents.start(p,null,0)==0 && !TowerEvents.inFight(p),
                "Challenge opened at a defeated tower");
    }

    private long previousFrame;
    private java.nio.file.Path film;
    private java.util.concurrent.ThreadPoolExecutor writer;
    private double pan(int elapsed) {
        double t=Math.min(1,Math.max(0,elapsed/(PAN-12.)));
        return t*t*(3-2*t);
    }
    private Vec3 target(double u) {
        return Vec3.atBottomCenterOf(roof).add(0,-30-2*u,0).add(bearing.scale(15-11*u));
    }
    void view(net.minecraft.client.Minecraft mc) {
        int age=frameAge;
        if(!FILM || age< -39) return;
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.hideGui=age<600 || age>=660;
        if(age>=600 && age<600+CHEST) {
            double v=Math.min(1,Math.max(0,(age-656)/52.));
            v=v*v*(3-2*v);
            mc.player.setXRot((float)(25-35*v));
            mc.player.setYRot((float)(180+47*v));
            return;
        }
        double u=Math.min(1,Math.max(0,(age-120)/310.));
        Vec3 look=startLook.lerp(finishLook,u*u*(3-2*u));
        if(age>=600+CHEST) {
            look=target(pan(age-600-CHEST));
        }
        var delta=look.subtract(mc.player.getEyePosition());
        float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        mc.player.setYRot(mc.player.getYRot()+net.minecraft.util.Mth.wrapDegrees(yaw-mc.player.getYRot()));
        mc.player.setXRot((float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance())));
    }
    void frame(net.minecraft.client.Minecraft mc) throws java.io.IOException {
        int age=frameAge;
        long now=System.nanoTime()/1000000;
        if(!FILM || age< -18 || age>=600+CHEST+PAN || done || now-previousFrame<36) return;
        // A camera relocation packet can trail its server tick by one rendered frame.
        if(age>=600+CHEST && mc.player.getY()<roof.getY()) return;
        if(film==null) {
            film=java.nio.file.Files.createTempDirectory(mc.gameDirectory.toPath(),"ruin-");
            writer=new java.util.concurrent.ThreadPoolExecutor(3,3,10,java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.ArrayBlockingQueue<>(9),r->{var t=new Thread(r);t.setDaemon(true);return t;},
                    new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
            LogUtils.getLogger().info("Castle film start {} wave={} dir={}",now,java.nio.file.Files.size(
                    mc.gameDirectory.toPath().resolve("orbit-sound.wav")),film);
        }
        previousFrame=now;
        var frame=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget());
        var path=film.resolve(now+"_"+age+".png");
        writer.execute(()->{try(frame){frame.writeToFile(path.toFile());}catch(java.io.IOException ex){throw new RuntimeException(ex);}});
    }
    void finish() {
        if(writer==null) return;
        writer.shutdown();
        try { writer.awaitTermination(10,java.util.concurrent.TimeUnit.SECONDS); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void checkOtherCastle(ServerPlayer p) {
        var level=p.serverLevel();
        var castle=level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(CASTLE);
        var at=level.getChunkSource().getGenerator().findNearestMapStructure(level,HolderSet.direct(castle),
                roof.offset(4096,0,0),100,false);
        check(at!=null,"Second castle unavailable");
        var start=level.getChunkAt(at.getFirst()).getStartForStructure(castle.value());
        check(start!=null && start.isValid(),"No second structure");
        for(var piece:start.getPieces()) {
            var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if(key==null || !key.getPath().equals("tffcbogaz")) continue;
            var box=piece.getBoundingBox();
            var feet=box.getCenter().atY(box.minY()).south(12);
            level.getChunkAt(feet);
            TowerArena.move(p,Vec3.atBottomCenterOf(feet),180);
            p.setOnGround(true);
            check(!CastleRuin.spent(level,feet) && TowerEvents.start(p,box.getCenter().atY(box.maxY()+1),0)==1,
                    "Victory blocked a different final castle");
            var next=TowerEvents.current(p);
            check(next!=null && next.arena.natural && !next.arena.hasCheckpoint(),"Second castle inherited progress");
            next.discard();
            return;
        }
        throw new IllegalStateException("Second castle lacks gazebo");
    }
}
