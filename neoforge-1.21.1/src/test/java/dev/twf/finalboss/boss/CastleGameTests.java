package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class CastleGameTests {
    private static ResourceLocation tf(String path) { return ResourceLocation.fromNamespaceAndPath("twilightforest",path); }
    @GameTest(template="arena",batch="castle",timeoutTicks=600)
    public static void castleActivation(GameTestHelper h) {
        if (!Boolean.getBoolean("twffinalboss.knightCastle")) { h.succeed(); return; }
        var level=h.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,tf("twilight_forest")));
        h.assertTrue(level!=null,"-PknightCastle requires -PtwilightJar pointing to Twilight Forest 1.21.1");
        var castle=level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,tf("final_castle")));
        var result=level.getChunkSource().getGenerator().findNearestMapStructure(level,
                HolderSet.direct(castle),BlockPos.ZERO,100,false);
        h.assertTrue(result!=null,"Cannot locate final castle");
        BlockPos pos=result.getFirst();
        var start=level.getChunkAt(pos).getStartForStructure(castle.value());
        LogUtils.getLogger().info("Castle at {} seed {}",pos,level.getSeed());
        h.assertTrue(start!=null && start.isValid(),"Missing final castle at "+pos);
        var violet=BuiltInRegistries.BLOCK.get(tf("violet_force_field"));
        BoundingBox gazebo=null;
        var roofs=new java.util.ArrayList<BoundingBox>();
        for (var piece:start.getPieces()) {
            var bounds=piece.getBoundingBox();
            var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if (tf("tffcro9cr").equals(key)) roofs.add(bounds);
            if (tf("tffcbogaz").equals(key)) gazebo=bounds;
        }
        h.assertTrue(gazebo!=null,"Missing castle gazebo piece");
        LogUtils.getLogger().info("Castle extent {} from {} pieces, gazebo {}",start.getBoundingBox(),start.getPieces().size(),gazebo);
        var clicked=gazebo.getCenter().atY(gazebo.maxY()).south(8);
        var feetOnRoof=gazebo.getCenter().atY(gazebo.minY());
        h.assertTrue(level.getBlockState(clicked).is(violet)
                && TowerArena.gazebo(level,clicked)!=null,"Missing natural gazebo trigger");
        var base=TowerArena.gazebo(level,clicked);
        // The test teleports directly to freshly generated chunks before their first tick.
        // Finish vanilla structure connections on the violet roof before snapshotting block states.
        var chunk=new net.minecraft.world.level.ChunkPos(base);
        for(int x=-2;x<=2;x++) for(int z=-2;z<=2;z++)
            level.getChunk(chunk.x+x,chunk.z+z).postProcessGeneration();
        h.assertTrue(level.getBlockState(feetOnRoof.below()).is(BuiltInRegistries.BLOCK.get(tf("violet_castle_rune_brick"))),
                "Not the original rune-brick castle roof");
        var original=new HashMap<BlockPos,BlockState>();
        // Include the parapets, corner walls, eaves and doors in the restoration check.
        for(var p:BlockPos.betweenClosed(feetOnRoof.offset(-24,-1,-24),feetOnRoof.offset(24,14,24)))
            original.put(p.immutable(),level.getBlockState(p));
        h.assertTrue(base.equals(TowerArena.castleAt(level,clicked.above())),"Practice command missed roof");
        h.assertTrue(base.equals(TowerArena.castleAt(level,feetOnRoof)),"Practice command missed cage interior");
        for(int requested:new int[]{9,15,16,24}) {
            TowerArena test=TowerArena.onCastle(level,base,requested);
            h.assertTrue(test!=null,"Cannot use custom size");
            try {
                h.assertTrue(test.radius==24 && test.tiles.isEmpty(),"Legacy radius cropped or replaced the stone roof");
                checkRoof(h,test,feetOnRoof,gazebo,original);
                for(int i=0;i<6;i++) {
                    h.assertTrue(base.equals(TowerArena.castleAt(level,BlockPos.containing(test.sites[i]))),"Command missed site "+i);
                }
            } finally {test.clean();}
            checkRestored(h,level,original);
        }
        // Simulate a player build only in this disposable GameTest world.
        for(var obstructed:List.of(feetOnRoof.above().south(2),feetOnRoof.east(22),feetOnRoof.east(24).south(2))) {
            var air=level.getBlockState(obstructed);
            h.assertTrue(air.isAir(),"Unexpected obstruction at "+obstructed);
            try {
                level.setBlock(obstructed,Blocks.STONE.defaultBlockState(),2);
                var blocked=TowerArena.build(level,base,10);
                if(blocked!=null) blocked.clean();
                h.assertTrue(blocked==null && level.getBlockState(obstructed).is(Blocks.STONE),
                        "Occupied roof must reject a fight without lifting it");
            } finally {level.setBlock(obstructed,air,2);}
        }
        checkRestored(h,level,original);
        checkCastleTravel(h,level,feetOnRoof,gazebo,original);
        LogUtils.getLogger().info("Castle sizes, command sites, obstruction, four wall triggers and free demo travel passed");
        var garrison=GarrisonCastleChecks.populate(h,level,start,feetOnRoof);
        FakePlayer p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"KnightPilot"));
        p.setPos(Vec3.atBottomCenterOf(clicked.above()));
        p.setOnGround(true);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_SWORD));
        var hit=new BlockHitResult(Vec3.atCenterOf(clicked).add(0,.5,0),Direction.UP,clicked,false);
        var ordinary=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,clicked,hit);
        NeoForge.EVENT_BUS.post(ordinary);
        h.assertTrue(!ordinary.isCanceled() && level.getEntitiesOfClass(ApocalypseKnight.class,
                new AABB(clicked).inflate(64)).isEmpty(),"Ordinary click started a fight");
        p.setShiftKeyDown(true);
        var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,clicked,hit);
        NeoForge.EVENT_BUS.post(event);
        var bosses=level.getEntitiesOfClass(ApocalypseKnight.class,new AABB(clicked).inflate(64));
        try {
            h.assertTrue(event.isCanceled() && bosses.size()==1,"Natural trigger failed "+event.isCanceled()+"/"+bosses.size());
            GarrisonCastleChecks.suspended(h,level,garrison);
            var boss=bosses.get(0);
            var tiles=List.copyOf(boss.arena.tiles);
            h.assertTrue(boss.team().contains(p) && tiles.isEmpty() && boss.arena.natural,"Bad admission/floor");
            var sky=boss.arena.flight;
            var extent=start.getBoundingBox();
            h.assertTrue(sky.minX()<=extent.minX() && sky.maxX()>=extent.maxX() &&
                    sky.minZ()<=extent.minZ() && sky.maxZ()>=extent.maxZ() &&
                    sky.minY()<=Math.max(level.getMinBuildHeight(),extent.minY()) &&
                    sky.maxY()>=Math.min(level.getMaxBuildHeight()-2,extent.maxY()),"Missing registered castle bounds");
            double farthest=0;
            for(var piece:start.getPieces()) {
                var bounds=piece.getBoundingBox();
                for(var point:List.of(new Vec3(bounds.minX()+.5,bounds.minY(),bounds.minZ()+.5),
                        new Vec3(bounds.maxX()+.5,bounds.maxY(),bounds.maxZ()+.5))) {
                    if(point.y<level.getMinBuildHeight() || point.y>level.getMaxBuildHeight()-2) continue;
                    h.assertTrue(sky.contains(point) && sky.clamp(point,0).equals(point),
                            "Castle flight clips "+piece.getType()+" at "+point);
                    farthest=Math.max(farthest,boss.center().distanceTo(point));
                }
            }
            h.assertTrue(farthest>100 && sky.minY()<boss.center().y-60 && sky.maxY()>boss.center().y+20,
                    "Castle flight still tied to gazebo");
            LogUtils.getLogger().info("Full castle flight X {}..{} Y {}..{} Z {}..{} max tested distance {}",
                    sky.minX(),sky.maxX(),sky.minY(),sky.maxY(),sky.minZ(),sky.maxZ(),farthest);
            for (int i=1;i<=4;i++) {
                BlockPos feet=BlockPos.containing(boss.site(i));
                h.assertTrue(roofs.stream().anyMatch(box -> box.getCenter().atY(feet.getY()).equals(feet)
                        && feet.getY()<box.maxY() && feet.getY()>box.minY()),"Platform misses generated roof "+feet);
            }
            checkRoof(h,boss.arena,feetOnRoof,gazebo,original);
            var saved=new HashMap<BlockPos,BlockState>();
            int walkable=0;
            var rune=BuiltInRegistries.BLOCK.get(tf("violet_castle_rune_brick"));
            for(int slot=0;slot<6;slot++) {
                int r=boss.arena.radius(slot);
                h.assertTrue(r==(slot==0?24:slot==4?5:3),"Bad roof radius");
                var c=boss.site(slot);
                for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) {
                    var foot=c.add(x,0,z);
                    if(slot==0) {
                        boolean deck=level.getBlockState(BlockPos.containing(foot).below()).is(rune);
                        h.assertTrue(boss.arena.onDeck(foot)==deck,"Roof mask missed the stone at "+foot);
                        if(!deck) {
                            var target=boss.arena.nearestDeck(foot);
                            var horse=boss.arena.nearestDeck(foot,1.025);
                            h.assertTrue(boss.arena.onDeck(target) && boss.arena.onDeck(horse)
                                    && !level.getBlockCollisions(null,new AABB(horse.x-1.025,horse.y,horse.z-1.025,
                                            horse.x+1.025,horse.y+3.35,horse.z+1.025)).iterator().hasNext(),
                                    "Projected landing intersects a tower or parapet at "+foot);
                            continue;
                        }
                        walkable++;
                        h.assertTrue(boss.arena.nearestDeck(foot).equals(foot),"Open target moved at "+foot);
                    }
                    var box=new AABB(foot.x-.3,foot.y,foot.z-.3,foot.x+.3,foot.y+1.8,foot.z+.3);
                    h.assertTrue(level.noCollision(box) && !level.noCollision(box.move(0,-.01,0)),"No footing at "+foot);
                    var block=BlockPos.containing(foot.add(0,-.01,0));
                    saved.put(block,level.getBlockState(block));
                }
            }
            h.assertTrue(walkable==2193 && saved.size()==2461,"Wrong footprint "+walkable+" / "+saved.size());
            LogUtils.getLogger().info("Castle admission passed, arena {}",List.of(boss.arena.sites));
            playThrough(h,p,boss);
            // These tests step the boss inside one world tick. Advance the
            // separate post-victory deadline without moving the world clock.
            long resealAt=level.getGameTime()+TowerArena.RESEAL;
            TowerArena.reseal(level,resealAt-1,null);
            h.assertTrue(level.getBlockState(clicked).is(KnightRegistry.SLEEPING_FIELD.get()),"Cage obscured the victory burst");
            TowerArena.reseal(level,resealAt,null);
            LogUtils.getLogger().info("Castle checked {} original floor blocks",saved.size());
            saved.forEach((pos2,state)->h.assertTrue(level.getBlockState(pos2)==state,"Changed original roof "+pos2));
            h.assertTrue(!boss.arena.hasCheckpoint() && boss.arena.lootChest.equals(feetOnRoof.south(13))
                    && level.getBlockState(boss.arena.lootChest).is(BuiltInRegistries.BLOCK.get(tf("twilight_oak_chest")))
                    && level.isEmptyBlock(boss.arena.lootChest.above()),"Victory chest sealed inside the field");
            checkCheckpoint(h,level,feetOnRoof,clicked);
            LootChecks.chest(h,boss.arena,2);
            LootChecks.clear(boss.arena);
            checkRestored(h,level,original);
            h.assertTrue(level.getBlockState(clicked).is(violet),"Destroyed castle field");
        } finally { for (var boss:bosses) if (!boss.isRemoved()) boss.discard(); }
        h.succeed();
    }

    private static ApocalypseKnight challenge(GameTestHelper h,ServerPlayer p,BlockPos wall) {
        p.setOnGround(true);
        p.setShiftKeyDown(true);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_SWORD));
        var hit=new BlockHitResult(Vec3.atCenterOf(wall),Direction.SOUTH,wall,false);
        var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,wall,hit);
        NeoForge.EVENT_BUS.post(event);
        var k=TowerEvents.current(p);
        h.assertTrue(event.isCanceled() && k!=null && k.countdown==200,"Sword could not open "+wall);
        p.setPos(k.center());
        return k;
    }
    private static void step(ApocalypseKnight k,int ticks) {
        for(int i=0;i<ticks;i++) {
            k.tickCount++;
            k.tick();
            for(var p:k.team()) Fx.take(p);
        }
    }
    private static void checkCheckpoint(GameTestHelper h,ServerLevel level,BlockPos roof,BlockPos lid) {
        var wall=roof.south(TowerArena.WALL).above();
        var first=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"BeforeWipe"));
        var other=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"SecondPilot"));
        var retry=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"AfterWipe")) {
            final java.util.List<String> overlays=new java.util.ArrayList<>();
            @Override public void displayClientMessage(net.minecraft.network.chat.Component message,boolean overlay) {
                if(overlay) overlays.add(message.getString());
            }
            @Override public boolean hasPermissions(int level) { return true; }
        };
        var pilot=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"FinalPilot"));
        var players=List.of(first,other,retry,pilot);
        for(var p:players) p.setPos(Vec3.atBottomCenterOf(roof.south(12)));
        try {
            var violet=level.getBlockState(wall);
            var early=challenge(h,first,wall);
            step(early,201);
            early.rotation.enter(3);
            TowerEvents.logout(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(first));
            h.assertTrue(early.isRemoved() && !early.arena.hasCheckpoint() && early.arena.lootChest==null
                    && level.getBlockState(wall)==violet,"Phase three exit failed to restore original field");
            var k=challenge(h,first,wall);
            h.assertTrue(!k.arena.hasCheckpoint() && k.getHealth()==k.getMaxHealth(),"Victory left an air checkpoint");
            h.assertTrue(k.join(other),"No second fighter");
            other.setPos(k.center());
            k.countdown=0;
            k.rotation.enter(3);
            k.setHealth(k.getMaxHealth()*Rotation.threshold(3));
            step(k,1);
            h.assertTrue(k.rotation.phase==4 && k.arena.hasCheckpoint(),"Air phase did not save");
            h.assertTrue(k.seals.mask()==0 && k.getHealth()==500,
                    "Intact crown healed at the air checkpoint");
            var saved=TowerCheckpoints.load(TowerCheckpoints.get(level).save(new net.minecraft.nbt.CompoundTag(),level.registryAccess()));
            h.assertTrue(saved.contains(roof) && !saved.contains(roof.east(512)),"Checkpoint is not local to the castle");
            first.setHealth(0);
            step(k,1);
            h.assertTrue(k.isAlive() && k.team().size()==1 && level.getBlockState(wall).is(KnightRegistry.SLEEPING_FIELD.get()),
                    "One casualty closed a live fight");
            other.setHealth(0);
            step(k,1);
            var yellow=KnightRegistry.YELLOW_FIELD.get();
            h.assertTrue(k.isRemoved() && k.arena.lootChest==null && level.getBlockState(wall).is(yellow)
                    && level.getBlockState(lid).is(yellow) && !level.getBlockState(wall).getCollisionShape(level,wall).isEmpty(),
                    "Wipe missed yellow reseal or created loot");
            retry.setOnGround(true);
            h.assertTrue(TowerEvents.range(retry,"demo",0)==1,"Demo rejected at checkpoint");
            step(TowerEvents.current(retry),3);
            h.assertTrue(retry.overlays.stream().anyMatch(msg->msg.contains("第一声马蹄")),"Missing demo narration");
            h.assertTrue(TowerEvents.current(retry).rotation.phase==1 && TowerEvents.leave(retry)==1
                    && level.getBlockState(wall).is(yellow),"Demo consumed the checkpoint");
            retry.overlays.clear();
            var resumed=challenge(h,retry,wall);
            h.assertTrue(resumed.join(pilot),"Second pilot could not join the resumed countdown");
            pilot.setPos(resumed.center());
            step(resumed,200);
            h.assertTrue(resumed.rotation.phase==4 && resumed.ritual()==4 && pilot.getAbilities().mayfly
                    && Math.abs(resumed.getHealth()/resumed.getMaxHealth()-Rotation.threshold(3))<.0001,
                    "Rematch skipped takeoff or healed during assembly");
            step(resumed,KnightRite.CHANGE);
            h.assertTrue(resumed.cast instanceof AerialCast && resumed.cast.id==601,"Wrong first move after wipe");
            step(resumed,5);
            h.assertTrue(retry.overlays.isEmpty(),"Live fight showed tutorial text "+retry.overlays);
            resumed.rotation.enter(5);
            TowerEvents.logout(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(retry));
            TowerEvents.logout(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(pilot));
            h.assertTrue(resumed.isRemoved() && level.getBlockState(wall).is(yellow) && resumed.arena.lootChest==null,
                    "Phase five logout lost the checkpoint");
            var last=challenge(h,pilot,wall);
            step(last,200);
            h.assertTrue(last.rotation.phase==4,"Phase five wipe did not resume at four");
            last.rotation.enter(5);
            last.setHealth(20);
            last.fixed(pilot,99999);
            step(last,640);
            h.assertTrue(!last.isAlive() && !last.arena.hasCheckpoint(),"Final victory did not reset progress");
            LootChecks.chest(h,last.arena,1);
            LootChecks.clear(last.arena);
            TowerArena.reseal(level,Long.MAX_VALUE,null);
            LogUtils.getLogger().info("Castle checkpoint passed: wipe, yellow field, demo isolation, air restart, logout and reset");
        } finally {
            for(var p:players) {
                var k=TowerEvents.current(p);
                if(k!=null) k.discard();
                Fx.take(p);
            }
        }
    }

    private static void checkRoof(GameTestHelper h,TowerArena arena,BlockPos feet,BoundingBox gazebo,
                                  Map<BlockPos,BlockState> original) {
        var level=arena.level;
        h.assertTrue(arena.natural && arena.sites[0].equals(Vec3.atBottomCenterOf(feet)),
                "Battle is not on the lower castle roof: "+arena.sites[0]);
        int r=arena.radius;
        var view=new Fx.Scene(1,0,r,Fx.Scene.CASTLE_ROOF,List.of(arena.sites));
        for(int i=0;i<6;i++) h.assertTrue(arena.radius(i)==view.radius(i),"Client roof radius differs at "+i);
        h.assertTrue(r==24 && arena.contains(0,arena.sites[5]) && arena.contains(5,arena.sites[5]),
                "South relay not available from the stone roof");
        for(var p:BlockPos.betweenClosed(feet.offset(-r,-1,-r),feet.offset(r,-1,r))) {
            h.assertTrue(level.getBlockState(p)==original.get(p)
                            && (!arena.onDeck(Vec3.atBottomCenterOf(p)) || level.getBlockState(p).isFaceSturdy(level,p,Direction.UP)),
                    "Changed or unstable tower floor at "+p);
        }
        // The old cage is completely open, the stone towers above the corners remain solid.
        var clear=new AABB(gazebo.minX(),feet.getY(),gazebo.minZ(),gazebo.maxX()+1,gazebo.maxY()+1,gazebo.maxZ()+1);
        h.assertTrue(!level.getBlockCollisions(null,clear).iterator().hasNext(),"Blocked sight line through main cage");
    }

    private static void checkRestored(GameTestHelper h,ServerLevel level,Map<BlockPos,BlockState> original) {
        original.forEach((p,state)->{
            if (level.getBlockState(p)!=state) h.fail("Castle block not restored at "+p+" expected "+state+" found "+level.getBlockState(p));
        });
    }

    private static void checkCastleTravel(GameTestHelper h,ServerLevel level,BlockPos feet,BoundingBox gazebo,
                                          Map<BlockPos,BlockState> original) {
        // FakePlayer ignores teleports. Use a real player with a packet sink to verify both ends.
        var p=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"RoofVisitor"),ClientInformation.createDefault()) {
            @Override protected int getPermissionLevel() { return 2; }
        };
        new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(p.getGameProfile(),false)) {
            @Override public void send(Packet<?> packet,PacketSendListener listener) {}
        };
        p.setPos(Vec3.atBottomCenterOf(feet.south(12)));
        level.addNewPlayer(p);
        try {
            for(var side:Direction.Plane.HORIZONTAL) {
                var wall=feet.relative(side,10).above();
                var home=Vec3.atBottomCenterOf(feet.relative(side,12));
                p.setPos(home);
                p.setOnGround(true);
                p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_SWORD));
                p.setShiftKeyDown(true);
                var hit=new BlockHitResult(Vec3.atCenterOf(wall),side,wall,false);
                var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,wall,hit);
                NeoForge.EVENT_BUS.post(event);
                var boss=TowerEvents.current(p);
                h.assertTrue(event.isCanceled() && boss!=null,"Missed "+side+" cage entrance");
                checkRoof(h,boss.arena,feet,gazebo,original);
                h.assertTrue(p.getY()==feet.getY() && p.position().distanceTo(boss.center())<=boss.radius()
                        && level.noCollision(p,p.getBoundingBox()) && !level.noCollision(p,p.getBoundingBox().move(0,-.01,0)),
                        "Unsafe castle admission from "+side+" to "+p.position());
                if(side==Direction.NORTH) TowerJudgementTests.checkNaturalRoof(h,boss,p);
                h.assertTrue(TowerEvents.leave(p)==1 && !TowerEvents.inFight(p) && boss.isRemoved()
                        && p.position().equals(home) && !p.getPersistentData().contains("twffinalboss:return"),
                        "Did not return to "+side+" entrance: "+p.position());
                checkRestored(h,level,original);
            }
            p.setShiftKeyDown(false);
            var ceiling=feet.atY(gazebo.maxY()).east(3).north(6);
            var top=Vec3.atBottomCenterOf(ceiling).add(0,
                    level.getBlockState(ceiling).getCollisionShape(level,ceiling).max(Direction.Axis.Y),0);
            // A bystander originally standing on the lid must survive its disappearance.
            p.setPos(top);
            var open=TowerArena.onCastle(level,TowerArena.gazebo(level,ceiling),10);
            h.assertTrue(open!=null,"Cannot open occupied cage");
            try {
                p.setPos(Vec3.atBottomCenterOf(feet.east(3).north(6)));
                var drop=new LivingFallEvent(p,(float)(top.y-p.getY()),1);
                NeoForge.EVENT_BUS.post(drop);
                h.assertTrue(drop.isCanceled(),"Bystander took fall damage from the opening cage");
                var later=new LivingFallEvent(p,10,1);
                NeoForge.EVENT_BUS.post(later);
                h.assertTrue(!later.isCanceled(),"Unrelated future falls must not receive protection");
            } finally { open.clean(); }
            h.assertTrue(!gazebo.isInside(p.blockPosition()),"Bystander sealed inside restored walls");
            checkRestored(h,level,original);
            var outside=Vec3.atBottomCenterOf(feet.west(18).south(4));
            for(boolean fromTop:new boolean[]{true,false}) {
                var entry=fromTop?top:outside;
                p.moveTo(entry.x,entry.y,entry.z,37,-19);
                p.setOnGround(true);
                h.assertTrue(TowerEvents.range(p,"demo",0)==1,"Could not start demo from "+entry);
                var demo=TowerEvents.current(p);
                h.assertTrue(demo!=null && demo.demo(),"No demo on natural roof");
                checkRoof(h,demo.arena,feet,gazebo,original);
                h.assertTrue(p.getX()==entry.x && p.getZ()==entry.z && p.getY()==feet.getY()
                        && p.getYRot()==37 && p.getXRot()==-19,"Demo entry took control of camera or position");
                // Change the viewing direction and walk away from the point of entry.
                var view=Vec3.atBottomCenterOf(feet.south(fromTop?5:19));
                p.moveTo(view.x,view.y,view.z,-50,27);
                for(int i=0;i<45;i++) { demo.tickCount++; demo.tick(); }
                h.assertTrue(p.position().equals(view) && p.getYRot()==-50 && p.getXRot()==27,
                        "Demo snapped a player back to the battle platform");
                h.assertTrue(TowerEvents.leave(p)==1 && !TowerEvents.inFight(p) && demo.isRemoved(),
                        "Demo did not close on viewer exit");
                checkRestored(h,level,original);
                h.assertTrue(p.getYRot()==-50 && p.getXRot()==27 && !p.getPersistentData().contains("twffinalboss:return"),
                        "Returning from a demo reset the camera or leaked the return point");
                h.assertTrue(level.noCollision(p,p.getBoundingBox()) && !level.noCollision(p,p.getBoundingBox().move(0,-.01,0))
                        && !gazebo.isInside(p.blockPosition()),"Demo viewer trapped by restored cage at "+p.position());
                if(!fromTop) h.assertTrue(p.position().equals(Vec3.atBottomCenterOf(feet.south(19))),
                        "Ending a demo moved a viewer already outside the cage");
            }
        } finally {
            var boss=TowerEvents.current(p);
            if(boss!=null) boss.discard();
            Fx.take(p);
            level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
        }
    }

    /** Exercise the complete, unforced rotation with two server players. No health or phase edits. */
    private static void playThrough(GameTestHelper h,FakePlayer a,ApocalypseKnight boss) {
        var level=boss.world();
        var b=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"TowerRelay"));
        b.setPos(a.position());
        b.setOnGround(true);
        a.setShiftKeyDown(false);
        level.addNewPlayer(a);
        level.addNewPlayer(b);
        try {
            h.assertTrue(boss.join(b),"Could not join natural castle fight");
            int ticks=0, hits=0, interrupts=0, previous=-1, coops=0;
            int slotA=-1, slotB=-1, airMoves=0;
            int relocated=0, lastStandTicks=0;
            Vec3 destination=null;
            // Forge's fake connection ignores teleport packets. Move the pilots to the assigned
            // sites when their roles change, and approach the rider for ordinary melee on landing.
            while (boss.isAlive() && ticks++<8000) {
                if (slotA!=boss.siteOf(a)) a.setPos(boss.site(slotA=boss.siteOf(a)));
                if (slotB!=boss.siteOf(b)) b.setPos(boss.site(slotB=boss.siteOf(b)));
                if (boss.inFinale()) {
                    int age=boss.finaleAge();
                    h.assertTrue(age==lastStandTicks-40 && boss.team().size()==2 && !boss.allowsDamage(a)
                            && !boss.allowsDamage(b) && a.getAbilities().mayfly && b.getAbilities().mayfly,
                            "Castle finale lost a pilot or skipped a beat at "+age);
                    if (age>=0) h.assertTrue(boss.position().distanceToSqr(boss.center())<.0001
                            && b.distanceToSqr(boss.center())>100*100,
                            "Castle finale tick "+age+" expected roof "+boss.center()+" but rider was at "
                                    +boss.position()+" and remote pilot at "+b.position());
                    if (age==599) h.assertTrue(boss.arena.lootChest==null && boss.arena.hasCheckpoint(),
                            "Victory granted before the last castle-wide volley");
                    lastStandTicks++;
                    boss.tickCount++;
                    boss.tick();
                    Fx.take(a);
                    Fx.take(b);
                    h.assertTrue(boss.isAlive()==(age<599),"Castle finale ended on the wrong tick "+age);
                    continue;
                }
                boss.tickCount++;
                boss.tick();
                h.assertTrue(boss.team().size()==2,"Unexpected party loss at tick "+ticks+" position "+boss.position());
                if (boss.cast instanceof CoopCast && boss.cast.t==1) coops++;
                if(boss.airBattle() && relocated!=boss.rotation.phase) {
                    relocated=boss.rotation.phase;
                    var sky=boss.arena.flight;
                    int x=(int)(relocated==4?sky.minX()+40:sky.maxX()-40);
                    int z=(int)(relocated==4?sky.minZ()+48:sky.maxZ()-48);
                    // Height queries on unloaded corners return the world floor.
                    level.getChunk(x>>4,z>>4);
                    level.getChunk(x>>4,(z+3)>>4);
                    var height=net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING;
                    double y=Math.max(level.getHeight(height,x,z),level.getHeight(height,x,z+3))+9;
                    destination=sky.clamp(new Vec3(x+.5,y,z+.5),4);
                    h.assertTrue(destination.distanceTo(boss.center())>100,"Pilot did not leave the old roof limit");
                    a.setPos(destination);
                    b.setPos(destination.add(0,0,3));
                }
                if(boss.cast instanceof AerialCast && boss.cast.t==1 && (airMoves & 1<<boss.rotation.phase)==0) {
                    h.assertTrue(destination!=null && boss.distanceToSqr(destination)<42*42
                            && a.position().equals(destination),"Lost party on remote approach");
                    LogUtils.getLogger().info("Castle phase {} pursued pilots {} blocks from gazebo at {}",
                            boss.rotation.phase,Math.round(destination.distanceTo(boss.center())),destination);
                    airMoves|=1<<boss.rotation.phase;
                }
                if (boss.cast instanceof EchoCast echo && echo.t==3) {
                    h.assertTrue(echo.id!=previous && !boss.allowsDamage(a),"Repeated king or unguarded echo");
                    previous=echo.id;
                    var king=EchoPattern.values()[echo.id-200];
                    a.lookAt(Anchor.EYES,boss.getBoundingBox().getCenter());
                    a.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(BuiltInRegistries.ITEM.get(tf(king.trophy))));
                    var use=new PlayerInteractEvent.RightClickItem(a,InteractionHand.MAIN_HAND);
                    NeoForge.EVENT_BUS.post(use);
                    h.assertTrue(use.isCanceled() && a.getMainHandItem().isEmpty(),"Echo throw did not consume exactly one trophy");
                    LogUtils.getLogger().info("Castle echo phase {} thrown {}",boss.rotation.phase,king);
                }
                if (boss.cast instanceof EchoCast echo && echo.t>18) h.fail("Projected trophy missed in "+echo.name());
                if (previous>0 && boss.cast==null && boss.broken() && boss.recovery==120 && interrupts<boss.rotation.phase-1) {
                    interrupts++;
                    a.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_SWORD));
                }
                if (boss.recovery<=0 || ticks%11!=0 || boss.rotation.pending(boss.getHealth()/boss.getMaxHealth())) continue;
                Vec3 beside=boss.position().add(0,0,1.8);
                if(boss.airBattle()) {
                    h.assertTrue(a.getAbilities().mayfly && b.getAbilities().mayfly,"Castle air phase lacks flight");
                    a.setPos(boss.arena.flight.clamp(beside,.5));
                } else a.setPos(boss.clamp(beside,.5));
                // Use capped hits during recovery, with lighter strikes during the second
                // fracture so it cannot skip the four-tower co-op opener.
                if (boss.hurt(a.damageSources().playerAttack(a),boss.rotation.phase==3 && boss.broken()?30:180)) hits++;
            }
            h.assertTrue(!boss.isAlive() && lastStandTicks==640 && coops>=2 && interrupts==2
                            && boss.rotation.phase==5 && airMoves==48 && hits>20,
                    "Incomplete castle fight after "+ticks+" ticks "+hits+" hits "+coops+" coops "+interrupts+" interrupts");
            h.assertTrue(!EchoCast.busy(level) && boss.team().isEmpty(),"Encounter not closed");
            h.assertTrue(!a.getAbilities().mayfly && !b.getAbilities().mayfly,"Flight leaked after victory");
            h.assertTrue(boss.seals.mask()==0 && a.getInventory().countItem(KnightRegistry.CROWN.get())==1
                    && b.getInventory().countItem(KnightRegistry.CROWN.get())==1,"Missing intact-seal victory crowns");
            LootChecks.chest(h,boss.arena,2);
            h.assertTrue(Victory.claim(a,1)==0 && Victory.claim(b,6)==0,"Victory paid twice");
            LogUtils.getLogger().info("Castle victory and shared chest passed after {} ticks, {} hits, {} co-op rounds and {} interrupts",
                    ticks,hits,coops,interrupts);
        } finally {
            boss.discard();
            level.removePlayerImmediately(a,Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(b,Entity.RemovalReason.DISCARDED);
        }
    }
}
