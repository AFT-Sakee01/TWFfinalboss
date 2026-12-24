package dev.twf.finalboss.boss;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A natural battlefield owns the component list of one final castle. */
@Mod.EventBusSubscriber(modid="twffinalboss")
final class TowerArena {
    private static final String RETURN = "twffinalboss:return";
    static final int WALL=10;
    static final int HEIGHT=12;
    // The 49-wide rune-brick roof includes the southern relay. The corner towers
    // and the individual merlons along the outside edge are not floor tiles.
    static final int MAIN_RADIUS=24;
    private static final int SOUTH=20, WIDTH=2*MAIN_RADIUS+1;
    private static final ResourceLocation CASTLE_BRICK=ResourceLocation.fromNamespaceAndPath("twilightforest","castle_brick");
    private record Descent(BlockPos roof,long expires) {}
    private static final Map<ServerPlayer,Descent> DESCENTS=new WeakHashMap<>();
    // Distance 4 keeps the five by five chunks containing the original roof and relays ticking.
    // The short expiry also bounds ticket lifetime if a server terminates a fight unexpectedly.
    private static final TicketType<BlockPos> FLIGHT = TicketType.create("twffinalboss_flight",
            Comparator.comparingLong(BlockPos::asLong),120);
    private static final ResourceKey<Structure> CASTLE = ResourceKey.create(Registries.STRUCTURE,
            ResourceLocation.fromNamespaceAndPath("twilightforest","final_castle"));
    private static final int[][] OFFSETS = {{0,0},{-24,-24},{-24,24},{24,24},{24,-24},{0,0}};
    final ServerLevel level;
    final Vec3[] sites = new Vec3[6];
    final Map<UUID,Integer> slots = new HashMap<>();
    final List<BlockPos> tiles = new ArrayList<>();
    BlockPos lootChest;
    final List<CastleCollapse.Part> pieces=new ArrayList<>();
    CastleCollapse collapse;
    BlockPos victoryFeet() {
        return natural && checkpointKey!=null?CastleRuin.landing(level,checkpointKey):null;
    }
    private BlockPos entry;
    BlockPos lootOrigin() {
        BlockPos feet=victoryFeet();
        if(feet!=null) return feet.north(2);
        if(natural) return BlockPos.containing(sites[0]).south(WALL+3);
        return entry==null?BlockPos.containing(sites[0]):entry;
    }
    private BlockPos checkpointKey;
    boolean hasCheckpoint() {
        return checkpointKey!=null && TowerCheckpoints.get(level).contains(checkpointKey);
    }
    void checkpoint(boolean unlocked) {
        if(checkpointKey!=null) TowerCheckpoints.get(level).set(checkpointKey,unlocked);
    }
    private final List<BlockPos> field = new ArrayList<>();
    // The reward, roster and flight settle immediately. Only the blocks that
    // would obscure the final burst stay open until the shock has passed.
    static final int RESEAL=72;
    private record Closing(ServerLevel level,BlockPos roof,long due,List<BlockPos> blocks) {
        void restore() {
            clearGazebo(level,roof);
            BlockPos yellow=TowerCheckpoints.get(level).contains(roof)?roof:null;
            for(var pos:blocks) SleepingField.release(level,pos,yellow);
        }
    }
    private static final List<Closing> CLOSING=new ArrayList<>();
    static void reseal(ServerLevel level,long now,BlockPos opening) {
        for(var it=CLOSING.iterator();it.hasNext();) {
            var c=it.next();
            if(c.level==level && (now>=c.due || c.roof.equals(opening))) {
                it.remove();
                c.restore();
            }
        }
    }
    @SubscribeEvent public static void afterNova(net.minecraftforge.event.TickEvent.LevelTickEvent event) {
        if(!CLOSING.isEmpty() && event.phase==net.minecraftforge.event.TickEvent.Phase.END
                && event.level instanceof ServerLevel world) reseal(world,world.getGameTime(),null);
    }
    @SubscribeEvent public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel world) reseal(world,Long.MAX_VALUE,null);
    }
    private BitSet deck;
    final int radius;
    final boolean managed;
    final TowerFlight flight=new TowerFlight(this);
    private BlockPos ticketOrigin;
    boolean natural;
    boolean gateSeen;
    final CastleLandmarks landmarks=new CastleLandmarks();
    int radius(int slot) { return slot==0 ? radius : natural && slot!=4 ? 3 : 5; }

    private boolean tile(int x,int z) {
        return Math.abs(x)<=MAIN_RADIUS && Math.abs(z)<=MAIN_RADIUS &&
                deck.get((z+MAIN_RADIUS)*WIDTH+x+MAIN_RADIUS);
    }
    private boolean fits(double x,double z,double half) {
        if(Math.max(Math.abs(x),Math.abs(z))+half>=MAIN_RADIUS+.5) return false;
        int x1=Mth.floor(x+half+.5),z1=Mth.floor(z+half+.5);
        for(int i=Mth.floor(x-half+.5);i<=x1;i++)
            for(int j=Mth.floor(z-half+.5);j<=z1;j++)
                if(!tile(i,j)) return false;
        return true;
    }
    boolean onDeck(Vec3 pos) {
        double x=pos.x-sites[0].x, z=pos.z-sites[0].z;
        return deck==null?Math.max(Math.abs(x),Math.abs(z))<=radius+.12:fits(x,z,0);
    }
    boolean contains(int slot,Vec3 pos) {
        Vec3 d=pos.subtract(sites[slot]);
        return d.y>=-.7 && d.y<=4 && (slot==0?onDeck(pos):Math.max(Math.abs(d.x),Math.abs(d.z))<=radius(slot)+.12);
    }
    Vec3 nearestDeck(Vec3 pos) { return nearestDeck(pos,0); }
    // Keep the precise target and elevation when possible. Only project blocked
    // points onto tile centres, with an optional footprint for the landing horse.
    Vec3 nearestDeck(Vec3 pos,double half) {
        if(deck==null) return pos;
        double x=pos.x-sites[0].x, z=pos.z-sites[0].z;
        if(fits(x,z,half)) return pos;
        double best=Double.POSITIVE_INFINITY;
        int bx=0,bz=0;
        for(int bit=deck.nextSetBit(0);bit>=0;bit=deck.nextSetBit(bit+1)) {
            int dx=bit%WIDTH-MAIN_RADIUS,dz=bit/WIDTH-MAIN_RADIUS;
            double distance=(dx-x)*(dx-x)+(dz-z)*(dz-z);
            if(distance<best && (half==0 || fits(dx,dz,half))) {
                best=distance;
                bx=dx;
                bz=dz;
            }
        }
        return new Vec3(sites[0].x+bx,pos.y,sites[0].z+bz);
    }

    static BlockPos gazebo(ServerLevel level,BlockPos clicked) {
        if (!level.dimension().location().toString().equals("twilightforest:twilight_forest")) return null;
        var start = level.structureManager().getStructureWithPieceAt(clicked,CASTLE);
        for (var piece : start.getPieces()) {
            var bounds = piece.getBoundingBox();
            if (bounds.isInside(clicked) && isPiece(piece,"tffcbogaz"))
                return new BlockPos(bounds.getCenter().getX(),bounds.maxY()+1,bounds.getCenter().getZ());
        }
        return null;
    }

    TowerArena(ServerLevel level, Vec3 main, int radius, boolean managed) {
        this.level=level;
        this.radius=radius;
        this.managed=managed;
        for (int i=0;i<6;i++) sites[i]=main.add(OFFSETS[i][0],i==5 ? -7 : 0,OFFSETS[i][1]);
    }

    static TowerArena build(ServerLevel level, BlockPos base, int radius) {
        if(TowerEvents.castleClosed(level,base)) return null;
        TowerArena arena = new TowerArena(level,Vec3.atBottomCenterOf(base.above(8)),radius,true);
        var anchor=gazebo(level,base.below());
        if (anchor!=null) return onCastle(level,anchor,radius);
        // Plan the complete footprint before placing a single tile.
        List<BlockPos> plan = new ArrayList<>();
        for (int i : new int[]{5,0,1,2,3,4}) {
            BlockPos start=BlockPos.containing(arena.sites[i]).below();
            if (i==0) start=BlockPos.containing(arena.sites[5]).above(6);
            int r = i==0 ? radius : 5;
            BlockPos floor = arena.freeLayer(start,r,i==0 ? 28 : 5);
            if (floor==null) {
                com.mojang.logging.LogUtils.getLogger().warn("No safe layer for tower {} above {}",i,start);
                return null;
            }
            arena.sites[i]=Vec3.atBottomCenterOf(floor.above());
            for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-r,0,-r),floor.offset(r,0,r))) plan.add(pos.immutable());
        }
        for (BlockPos pos : plan) {
            if (!TowerFloor.place(level,pos)) {
                com.mojang.logging.LogUtils.getLogger().warn("Failed to create battle surface at {} ({})", pos, level.getBlockState(pos));
                arena.clean();
                return null;
            }
            arena.tiles.add(pos);
        }
        arena.ticketOrigin=BlockPos.containing(arena.sites[0]);
        // The command origin stays fixed even when a previous run changed the available headroom.
        arena.checkpointKey=base.immutable();
        arena.keepFlightLoaded();
        return arena;
    }

    void keepFlightLoaded() {
        if (ticketOrigin!=null) level.getChunkSource().addRegionTicket(FLIGHT,new ChunkPos(ticketOrigin),4,ticketOrigin);
    }

    // A command on the tower roof should enter exactly the same fight as a sword click.
    static BlockPos castleAt(ServerLevel level,BlockPos feet) {
        if (!level.dimension().location().toString().equals("twilightforest:twilight_forest")) return null;
        for (int down=0;down<=4;down++) {
            var start=level.structureManager().getStructureWithPieceAt(feet.below(down),CASTLE);
            for (var piece:start.getPieces()) if (isPiece(piece,"tffcbogaz")) {
                var box=piece.getBoundingBox();
                var center=box.getCenter().atY(box.maxY()+1);
                if (Math.abs(feet.getX()-center.getX())<=30 && Math.abs(feet.getZ()-center.getZ())<=30
                        && Math.abs(feet.getY()-center.getY())<=18) return center;
            }
        }
        return null;
    }

    static TowerArena onCastle(ServerLevel level,BlockPos base,int legacyRadius) {
        if(TowerEvents.castleClosed(level,base)) return null;
        var start=level.structureManager().getStructureWithPieceAt(base.below(),CASTLE);
        TowerArena arena=new TowerArena(level,Vec3.ZERO,MAIN_RADIUS,true);
        arena.natural=true;
        if(!start.isValid()) return null;
        // Include the registered structure's terrain margin as well as every component.
        arena.flight.include(start.getBoundingBox());
        BlockPos[] floors=new BlockPos[6];
        List<BoundingBox> towers=new ArrayList<>(4);
        for(var piece:start.getPieces()) {
            var box=piece.getBoundingBox();
            // The first three phases use six specific rooftops. Air combat spans every
            // piece of this structure start, including bridges, outlying keeps and vaults.
            arena.flight.include(box);
            var type=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if(type!=null && type.getNamespace().equals("twilightforest")) {
                arena.landmarks.include(type.getPath(),box);
                if(type.getPath().startsWith("tffc"))
                    arena.pieces.add(new CastleCollapse.Part(box,type.getPath()));
            }
            var center=box.getCenter();
            if(isPiece(piece,"tffcbogaz") && box.isInside(base.below())) {
                if(box.getXSpan()!=2*WALL+1 || box.getZSpan()!=2*WALL+1 || box.getYSpan()!=HEIGHT) return null;
                // minY is the first air layer above the rune-brick roof, maxY is the purple lid.
                floors[0]=center.atY(box.minY()-1);
                floors[5]=floors[0].south(SOUTH);
            }
            if(!isPiece(piece,"tffcstto") && !isPiece(piece,"tffclato")) continue;
            int dx=center.getX()-base.getX(), dz=center.getZ()-base.getZ();
            if(Math.abs(dx)!=24 || Math.abs(dz)!=24) continue;
            int slot=dx<0 ? (dz<0?1:2) : (dz<0?4:3);
            floors[slot]=center.atY(box.maxY()-1);
            towers.add(box);
        }
        if(floors[0]==null) return null;
        // Reopening the same roof transfers no old timer to the next party.
        reseal(level,level.getGameTime(),floors[0].above());
        for(int i=0;i<6;i++) {
            if(floors[i]==null) return null;
            Vec3 site=arena.surface(floors[i],i==0?WALL:arena.radius(i),i==0?0:3);
            if(site==null) {
                com.mojang.logging.LogUtils.getLogger().warn("Unsafe castle roof {} at {}",i,floors[i]);
                return null;
            }
            arena.sites[i]=site;
        }
        if(!arena.mapDeck(floors[0],towers)) return null;
        arena.checkpointKey=floors[0].above();
        if(!arena.openGazebo(floors[0].above())) return null;
        arena.ticketOrigin=base;
        arena.keepFlightLoaded();
        return arena;
    }

    private boolean masonry(BlockPos p) {
        return CASTLE_BRICK.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()));
    }
    // Do not enter a corner tower through a door or fill its stairwell. Validate
    // every other original tile before changing even one block of the central cage.
    private boolean mapDeck(BlockPos floor,List<BoundingBox> towers) {
        deck=new BitSet(WIDTH*WIDTH);
        tiles: for(BlockPos p:BlockPos.betweenClosed(floor.offset(-radius,0,-radius),floor.offset(radius,0,radius))) {
            for(var tower:towers) if(tower.isInside(p)) continue tiles;
            int x=p.getX()-floor.getX(), z=p.getZ()-floor.getZ();
            if(Math.max(Math.abs(x),Math.abs(z))==radius && masonry(p) && masonry(p.above())) continue;
            var state=level.getBlockState(p);
            if(!level.getWorldBorder().isWithinBounds(p) || !state.isCollisionShapeFullBlock(level,p)
                    || !state.getFluidState().isEmpty() || state.is(KnightRegistry.FLOOR.get())) return false;
            deck.set((z+MAIN_RADIUS)*WIDTH+x+MAIN_RADIUS);
        }
        return true;
    }

    // Check the whole structure first, so a build on any tower prevents opening the cage.
    private boolean openGazebo(BlockPos roof) {
        List<BlockPos> plan=new ArrayList<>();
        BitSet chests=new BitSet();
        int r=radius;
        for(BlockPos pos:BlockPos.betweenClosed(roof.offset(-r,0,-r),roof.offset(r,HEIGHT+2,r))) {
            int x=pos.getX()-roof.getX(),z=pos.getZ()-roof.getZ();
            if(!tile(x,z)) continue;
            var state=level.getBlockState(pos);
            if(state.isAir()) continue;
            if(state.is(KnightRegistry.SLEEPING_FIELD.get())) return false;
            int h=pos.getY()-roof.getY();
            if(h==0 && z>WALL && state.hasBlockEntity() && KnightLoot.isReward(level,pos)) {
                chests.set((z+MAIN_RADIUS)*WIDTH+x+MAIN_RADIUS);
                continue;
            }
            // The small turrets have stone eaves eight blocks above the deck.
            if(h>=8 && Math.min(Math.abs(x),Math.abs(z))>=18 && masonry(pos)) continue;
            int d=Math.max(Math.abs(x),Math.abs(z));
            boolean shell=d<=WALL && h<HEIGHT && (d==WALL || h==HEIGHT-1);
            if(shell && SleepingField.compatible(state)) plan.add(pos.immutable());
            else if(!state.getCollisionShape(level,pos).isEmpty() || !state.getFluidState().isEmpty()) return false;
        }
        deck.andNot(chests);
        for(BlockPos pos:plan) {
            if(!SleepingField.open(level,pos)) {
                BlockPos yellow=hasCheckpoint()?roof:null;
                for(var previous:field) SleepingField.release(level,previous,yellow);
                field.clear();
                return false;
            }
            field.add(pos);
        }
        for(var p:level.players()) protectDescent(p,roof);
        return true;
    }

    // A bystander on the lid loses support when the seal opens. Protect only that drop.
    private static void protectDescent(ServerPlayer p,BlockPos roof) {
        var pos=p.blockPosition();
        if(Math.abs(pos.getX()-roof.getX())>WALL || Math.abs(pos.getZ()-roof.getZ())>WALL
                || Math.abs(p.getY()-roof.getY()-HEIGHT)>2) return;
        if(p.level().getBlockState(pos.atY(roof.getY()+HEIGHT-1)).is(KnightRegistry.SLEEPING_FIELD.get()))
            DESCENTS.put(p,new Descent(roof,p.level().getGameTime()+40));
    }
    @SubscribeEvent public static void descent(LivingFallEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)) return;
        var drop=DESCENTS.remove(p);
        if(drop==null || p.level().getGameTime()>drop.expires()) return;
        var roof=drop.roof();
        if(Math.abs(p.getY()-roof.getY())<1 && Math.abs(p.getX()-roof.getX()-.5)<=WALL+2 &&
                Math.abs(p.getZ()-roof.getZ()-.5)<=WALL+2
                && p.level().getBlockState(roof.above(HEIGHT-1)).is(KnightRegistry.SLEEPING_FIELD.get()))
            e.setCanceled(true);
    }

    // Use the actual top for feet, cues and hits.
    private Vec3 surface(BlockPos floor,int r,int clearance) {
        double top=-1;
        for(BlockPos pos:BlockPos.betweenClosed(floor.offset(-r,0,-r),floor.offset(r,0,r))) {
            if(!level.getWorldBorder().isWithinBounds(pos)) return null;
            var state=level.getBlockState(pos);
            var shape=state.getCollisionShape(level,pos);
            if(shape.isEmpty() || !state.getFluidState().isEmpty() || state.is(KnightRegistry.FLOOR.get())) return null;
            double y=shape.max(net.minecraft.core.Direction.Axis.Y);
            if(top<0) top=y;
            if(y!=top || y<=0 || y>1) return null;
            for(int h=1;h<=clearance;h++) {
                var p=pos.above(h);
                var above=level.getBlockState(p);
                if(!above.getCollisionShape(level,p).isEmpty() || !above.getFluidState().isEmpty()) return null;
            }
        }
        return Vec3.atBottomCenterOf(floor).add(0,top,0);
    }

    private static boolean isPiece(net.minecraft.world.level.levelgen.structure.StructurePiece piece,String path) {
        var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
        return key!=null && key.getNamespace().equals("twilightforest") && key.getPath().equals(path);
    }

    private BlockPos freeLayer(BlockPos start,int r,int clearance) {
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
        for (int y=start.getY();y<=start.getY()+32 && y+clearance<level.getMaxBuildHeight();y++) {
            int blocked=y-1;
            for (int x=-r;x<=r;x++) for (int z=-r;z<=r;z++) {
                for (int h=0;h<=clearance;h++) {
                    p.set(start.getX()+x,y+h,start.getZ()+z);
                    if (!level.getWorldBorder().isWithinBounds(p)) return null;
                    if (!level.isEmptyBlock(p)) blocked=Math.max(blocked,p.getY());
                }
            }
            if (blocked<y) return new BlockPos(start.getX(),y,start.getZ());
            y=blocked;
        }
        return null;
    }

    static void move(ServerPlayer player, Vec3 to,float yaw) {
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance=0;
        player.connection.teleport(to.x,to.y,to.z,yaw,0);
    }
    static void relocate(ServerPlayer p,Vec3 to) {
        p.stopRiding();
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
        p.connection.teleport(to.x,to.y,to.z,p.getYRot(),p.getXRot());
    }
    void recordEntry(ServerPlayer p) {
        if (managed) {
            if(entry==null) entry=p.blockPosition();
            CompoundTag tag=new CompoundTag();
            tag.putString("dimension",level.dimension().location().toString());
            tag.putDouble("x",p.getX()); tag.putDouble("y",p.getY()); tag.putDouble("z",p.getZ());
            tag.putFloat("yaw",p.getYRot());
            if(natural) {
                tag.putBoolean("natural",true);
                tag.putLong("roof",BlockPos.containing(sites[0]).asLong());
            }
            p.getPersistentData().put(RETURN,tag);
        }
        slots.put(p.getUUID(),0);
    }
    void admit(ServerPlayer p) { admit(p,false); }
    void admit(ServerPlayer p,boolean demo) {
        recordEntry(p);
        if (managed) {
            if(!demo) move(p,sites[0].add(0,0,3),180);
            else if(!natural) relocate(p,sites[0].add(0,0,3));
            else {
                Vec3 d=p.position().subtract(sites[0]);
                if(!p.getAbilities().flying && !field.isEmpty() && Math.abs(d.x)<=WALL+.5
                        && Math.abs(d.z)<=WALL+.5 && Math.abs(d.y-HEIGHT)<=2)
                    relocate(p,new Vec3(p.getX(),sites[0].y,p.getZ()));
            }
        }
    }
    static void returnHome(ServerPlayer p) { returnHome(p,false); }
    // A teammate may finish the fight while this player is offline. The temporary
    // ledge will then be gone. Resolve the saved roof again on the next login.
    void rememberRuinExit(ServerPlayer p) {
        if(collapse==null || checkpointKey==null || p.isDeadOrDying()) return;
        var tag=new CompoundTag();
        tag.putString("dimension",level.dimension().location().toString());
        tag.putLong("roof",checkpointKey.asLong());
        p.getPersistentData().put(RETURN,tag);
    }
    static void returnHome(ServerPlayer p,boolean demo) {
        CompoundTag data=p.getPersistentData();
        if (!data.contains(RETURN)) return;
        CompoundTag tag=data.getCompound(RETURN);
        data.remove(RETURN);
        if (p.isAlive() && !p.isRemoved() && tag.getString("dimension").equals(p.level().dimension().location().toString())) {
            if(tag.contains("roof")) {
                BlockPos roof=BlockPos.of(tag.getLong("roof"));
                var level=p.serverLevel();
                BlockPos landing=CastleRuin.landing(level,roof);
                if(landing!=null) {
                    level.getChunkAt(landing);
                    if(!level.isEmptyBlock(landing) || !level.isEmptyBlock(landing.above())
                            || !level.getBlockState(landing.below()).isCollisionShapeFullBlock(level,landing.below()))
                        landing=RuinLanding.find(level,roof);
                    if(landing!=null) {
                        p.stopFallFlying();
                        move(p,Vec3.atBottomCenterOf(landing),180);
                        return;
                    }
                }
            }
            if(demo && tag.getBoolean("natural")) {
                if(tag.contains("roof")) exitGazebo(p,BlockPos.of(tag.getLong("roof")));
                return;
            }
            Vec3 pos=returnPoint(p,tag);
            if(pos==null) return;
            if(demo) relocate(p,pos);
            else move(p,pos,tag.getFloat("yaw"));
            if(tag.contains("roof")) protectDescent(p,BlockPos.of(tag.getLong("roof")));
        }
    }
    // A re-login at an outlying castle piece can be hundreds of blocks from
    // the destination. Load the saved origin alone before checking clearance.
    static Vec3 returnPoint(ServerPlayer p,CompoundTag tag) {
        if(!tag.getString("dimension").equals(p.level().dimension().location().toString())
                || !tag.contains("x") || !tag.contains("y") || !tag.contains("z")) return null;
        Vec3 origin=new Vec3(tag.getDouble("x"),tag.getDouble("y"),tag.getDouble("z"));
        BlockPos block=BlockPos.containing(origin);
        if(!p.level().getWorldBorder().isWithinBounds(block) || p.level().isOutsideBuildHeight(block)) return null;
        p.serverLevel().getChunkAt(block);
        for(int i=0;i<=6;i++) {
            var pos=origin.add(0,i,0);
            var box=p.getBoundingBox().move(pos.subtract(p.position()));
            if(p.level().noCollision(p,box) && !p.level().containsAnyLiquid(box)) return pos;
        }
        return null;
    }
    static void clearGazebo(ServerLevel level,BlockPos roof) {
        for(var p:level.players()) exitGazebo(p,roof);
    }
    // A free camera may stop inside the field. Find the nearest walkable block on the
    // outside rim before the walls return. Anyone already outside keeps their exact pose.
    private static void exitGazebo(ServerPlayer p,BlockPos roof) {
        if(!p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        AABB room=new AABB(roof.offset(-WALL,0,-WALL),roof.offset(WALL+1,HEIGHT,WALL+1));
        if(!p.getBoundingBox().intersects(room) || p.getY()>=roof.getY()+HEIGHT-.4375) return;
        double best=Double.POSITIVE_INFINITY;
        Vec3 destination=null;
        for(int r=WALL+1;r<=WALL+5;r++) {
            for(int i=-r;i<=r;i++) for(int sign=-1;sign<=1;sign+=2) for(int axis=0;axis<2;axis++) {
                var pos=axis==0?roof.offset(sign*r,0,i):roof.offset(i,0,sign*r);
                var to=Vec3.atBottomCenterOf(pos);
                double dist=to.distanceToSqr(p.position());
                if(dist>=best || !p.level().getBlockState(pos.below()).isCollisionShapeFullBlock(p.level(),pos.below())) continue;
                if(!p.level().noCollision(p,p.getBoundingBox().move(to.subtract(p.position())))) continue;
                best=dist;
                destination=to;
            }
            if(destination!=null) break;
        }
        if(destination!=null) relocate(p,destination);
        else {
            // An altered castle may have no usable outside rim. The lid has three blocks
            // of clearance checked at entry. Only use it when a lid is actually returning.
            var lid=roof.above(HEIGHT-1);
            var above=Vec3.atBottomCenterOf(lid.above());
            if(p.level().getBlockState(lid).is(KnightRegistry.SLEEPING_FIELD.get())
                    && p.level().noCollision(p,p.getBoundingBox().move(above.subtract(p.position()))))
                relocate(p,above);
        }
    }
    void tower(ServerPlayer p,int slot) {
        if (!slots.containsKey(p.getUUID())) return;
        slots.put(p.getUUID(),slot);
        move(p,sites[slot],180);
    }
    void guard(ServerPlayer p) {
        int slot=slots.getOrDefault(p.getUUID(),0);
        if(contains(slot,p.position())) return;
        Vec3 c=sites[slot], v=p.position().subtract(c);
        double r=radius(slot)+.12;
        Vec3 dest=c.add(Mth.clamp(v.x,1-r,r-1),0,Mth.clamp(v.z,1-r,r-1));
        if (v.y<-.7 || v.y>4) dest=c;
        else if(slot==0 && deck!=null) dest=nearestDeck(dest,.3);
        move(p,dest,p.getYRot());
    }
    void clean() { clean(false); }
    void clean(boolean victory) {
        if(collapse!=null) collapse.abort();
        if(!field.isEmpty()) {
            var closure=new Closing(level,BlockPos.containing(sites[0]),level.getGameTime()+RESEAL,List.copyOf(field));
            if(natural && CastleRuin.spent(level,closure.roof)) {
                for(var pos:field) SleepingField.release(level,pos,null);
            } else if(victory && natural) CLOSING.add(closure);
            else closure.restore();
            field.clear();
        }
        if (ticketOrigin!=null) {
            level.getChunkSource().removeRegionTicket(FLIGHT,new ChunkPos(ticketOrigin),4,ticketOrigin);
            ticketOrigin=null;
        }
        slots.clear();
        for (BlockPos tile:tiles) TowerFloor.release(level,tile);
        tiles.clear();
    }
}
