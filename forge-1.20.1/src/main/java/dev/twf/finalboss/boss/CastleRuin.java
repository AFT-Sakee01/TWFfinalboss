package dev.twf.finalboss.boss;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Per-dimension tombstones. An uncommitted journal on disk means the fight was interrupted. */
@Mod.EventBusSubscriber(modid="twffinalboss")
final class CastleRuin extends SavedData {
    private final Map<BlockPos,Site> sites=new HashMap<>();
    private static final Set<String> MASONRY=Set.of("castle_brick","worn_castle_brick","cracked_castle_brick",
            "thick_castle_brick","castle_roof_tile","bold_castle_brick_pillar",
            "pink_castle_rune_brick","blue_castle_rune_brick","violet_castle_rune_brick","yellow_castle_rune_brick",
            "pink_castle_door","blue_castle_door","violet_castle_door","yellow_castle_door",
            "blue_force_field","pink_force_field","violet_force_field","green_force_field","orange_force_field");
    static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
    static CastleRuin get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(CastleRuin::load,CastleRuin::new,"twffinalboss_ruins");
    }
    static boolean spent(ServerLevel level,BlockPos pos) { return get(level).contains(pos); }
    boolean barred(BlockPos pos) {
        for(var s:sites.values()) if((s.clearing || s.won) && s.inStructure(pos)) return true;
        return false;
    }
    boolean disbanded(BlockPos roof) {
        var s=sites.get(roof);
        return s!=null && (s.clearing || s.won);
    }
    boolean contains(BlockPos pos) {
        for(var s:sites.values()) if(s.won && s.contains(pos)) return true;
        return false;
    }
    static boolean repairing(ServerLevel level,BlockPos pos) {
        for(var s:get(level).sites.values())
            if(!s.won && !s.active && s.contains(pos) && s.hasLoadedUndo(level)) return true;
        return false;
    }

    // Castle-specific blocks can extend outside a component's nominal Y range.
    // Shared vanilla decorations are only eligible inside the actual component.
    static boolean material(BlockState state) {
        if(state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        if(state.is(Blocks.CHISELED_QUARTZ_BLOCK) || state.is(Blocks.QUARTZ_STAIRS) || state.is(Blocks.OAK_FENCE)) return true;
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("twilightforest") &&
                (MASONRY.contains(id.getPath()) || id.getPath().equals("brown_thorns") || id.getPath().equals("green_thorns"));
    }

    static final class Site {
        final BlockPos roof;
        final List<CastleCollapse.Part> parts;
        final int minX,maxX,minZ,maxZ;
        final Set<Long> pending=new LinkedHashSet<>();
        final Map<Long,Map<BlockState,LongArrayList>> undo=new LinkedHashMap<>();
        boolean active,won,clearing;
        long safeUntil;
        BlockPos landing;
        Site(BlockPos roof,List<CastleCollapse.Part> parts) {
            this.roof=roof;
            this.parts=parts;
            minX=Math.min(roof.getX()-30,parts.stream().mapToInt(p->p.x0()-3).min().orElse(roof.getX()));
            maxX=Math.max(roof.getX()+30,parts.stream().mapToInt(p->p.x1()+3).max().orElse(roof.getX()));
            minZ=Math.min(roof.getZ()-30,parts.stream().mapToInt(p->p.z0()-3).min().orElse(roof.getZ()));
            maxZ=Math.max(roof.getZ()+30,parts.stream().mapToInt(p->p.z1()+3).max().orElse(roof.getZ()));
        }
        boolean contains(BlockPos p) {
            return p.getX()>=minX && p.getX()<=maxX && p.getZ()>=minZ && p.getZ()<=maxZ;
        }
        boolean inStructure(BlockPos p) {
            if(!contains(p)) return false;
            for(var piece:parts) if(piece.inside(p.getX(),p.getY(),p.getZ())) return true;
            return false;
        }
        boolean hasLoadedUndo(ServerLevel level) {
            for(long key:undo.keySet()) if(loaded(level,key)!=null) return true;
            return false;
        }
        void remember(BlockPos pos,BlockState state) {
            undo.computeIfAbsent(new ChunkPos(pos).toLong(),k->new IdentityHashMap<>())
                    .computeIfAbsent(state,k->new LongArrayList()).add(pos.asLong());
        }
    }

    static LevelChunk loaded(ServerLevel level,long key) {
        return level.getChunkSource().getChunkNow(ChunkPos.getX(key),ChunkPos.getZ(key));
    }
    Site begin(BlockPos roof,List<CastleCollapse.Part> parts) {
        var site=sites.computeIfAbsent(roof,p->new Site(p,parts));
        if(site.active || site.won) throw new IllegalStateException("Duplicate castle finale "+roof);
        site.active=true;
        setDirty();
        return site;
    }
    void settle(Site site,boolean victory) {
        site.active=false;
        site.clearing=false;
        site.won=victory;
        if(victory) site.undo.clear();
        else site.pending.clear();
        setDirty();
    }
    static BlockPos landing(ServerLevel level,BlockPos roof) {
        var s=get(level).sites.get(roof);
        if(s==null) return null;
        if(s.won) return s.landing;
        // During a late withdrawal the original entry may already be gone.
        return s.active || s.hasLoadedUndo(level)?roof.south(13):null;
    }

    @SubscribeEvent public static void fall(net.minecraftforge.event.entity.living.LivingFallEvent e) {
        if(!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) || p.level().isClientSide
                || TowerEvents.inFight(p) || !p.level().dimension().location().toString().equals("twilightforest:twilight_forest")) return;
        for(var site:get(p.serverLevel()).sites.values())
            if((site.active || site.safeUntil>p.level().getGameTime()) && site.contains(p.blockPosition())) {
                e.setCanceled(true);
                return;
            }
    }

    // Repairs and first visits to previously unloaded wings share a bounded world budget.
    // Checking getChunkNow avoids generating any distant chunk just to demolish it.
    private int wait;
    private final LongArrayList deferred=new LongArrayList();
    private long deferredKey;
    private Site owner;
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase==TickEvent.Phase.END && event.level instanceof ServerLevel level
                && level.dimension().location().toString().equals("twilightforest:twilight_forest"))
            get(level).service(level);
    }
    private void service(ServerLevel level) {
        if(sites.isEmpty() || --wait>0) return;
        int budget=512,reads=2;
        for(var it=sites.values().iterator();it.hasNext();) {
            var s=it.next();
            if(s.active) continue;
            if(s.won) {
                if(owner!=null && owner!=s) continue;
                for(var chunks=s.pending.iterator();chunks.hasNext();) {
                    long key=chunks.next();
                    if(owner!=null && key!=deferredKey) continue;
                    var chunk=loaded(level,key);
                    if(chunk==null) {
                        if(owner!=null) { owner=null; deferred.clear(); }
                        continue;
                    }
                    if(owner==null) {
                        owner=s;
                        deferredKey=key;
                        CastleCollapse.scan(level,chunk,s,deferred);
                        reads--;
                    }
                    while(!deferred.isEmpty()) {
                        BlockPos p=BlockPos.of(deferred.removeLong(deferred.size()-1));
                        if(material(chunk.getBlockState(p))) level.setBlock(p,Blocks.AIR.defaultBlockState(),FLAGS);
                        if(--budget==0) return;
                    }
                    CastleCollapse.signs(level,chunk,s.parts);
                    chunks.remove();
                    owner=null;
                    setDirty();
                    if(reads==0) return;
                }
            } else {
                for(var chunks=s.undo.entrySet().iterator();chunks.hasNext();) {
                    var entry=chunks.next();
                    var chunk=loaded(level,entry.getKey());
                    if(chunk==null) continue;
                    for(var group:entry.getValue().entrySet()) {
                        var positions=group.getValue();
                        while(!positions.isEmpty()) {
                            BlockPos pos=BlockPos.of(positions.removeLong(positions.size()-1));
                            if(chunk.getBlockState(pos).isAir()) level.setBlock(pos,group.getKey(),FLAGS);
                            setDirty();
                            if(--budget==0) return;
                        }
                    }
                    chunks.remove();
                }
                if(s.undo.isEmpty()) { it.remove(); setDirty(); }
            }
        }
        wait=20;
    }
    @Override public CompoundTag save(CompoundTag root) {
        ListTag records=new ListTag();
        for(var site:sites.values()) {
            CompoundTag tag=new CompoundTag();
            tag.putLong("Roof",site.roof.asLong());
            tag.putBoolean("Won",site.won);
            if(site.landing!=null) tag.putLong("Landing",site.landing.asLong());
            ListTag pieces=new ListTag();
            for(var part:site.parts) pieces.add(new IntArrayTag(part.bounds()));
            tag.put("Pieces",pieces);
            if(site.won) tag.putLongArray("Pending",site.pending.stream().mapToLong(Long::longValue).toArray());
            else {
                ListTag journal=new ListTag();
                for(var states:site.undo.values()) for(var pair:states.entrySet()) {
                    CompoundTag row=NbtUtils.writeBlockState(pair.getKey());
                    row.putLongArray("Positions",pair.getValue().toLongArray());
                    journal.add(row);
                }
                tag.put("Restore",journal);
            }
            records.add(tag);
        }
        root.put("Castles",records);
        return root;
    }
    static CastleRuin load(CompoundTag root) {
        var result=new CastleRuin();
        for(var item:root.getList("Castles",Tag.TAG_COMPOUND)) {
            var tag=(CompoundTag)item;
            var parts=new ArrayList<CastleCollapse.Part>();
            for(var box:tag.getList("Pieces",Tag.TAG_INT_ARRAY)) {
                int[] b=((IntArrayTag)box).getAsIntArray();
                if(b.length==7) parts.add(new CastleCollapse.Part(b[0],b[1],b[2],b[3],b[4],b[5],b[6]));
            }
            var site=new Site(BlockPos.of(tag.getLong("Roof")),parts);
            site.won=tag.getBoolean("Won");
            if(tag.contains("Landing")) site.landing=BlockPos.of(tag.getLong("Landing"));
            if(site.won) for(long key:tag.getLongArray("Pending")) site.pending.add(key);
            else for(var group:tag.getList("Restore",Tag.TAG_COMPOUND)) {
                var row=(CompoundTag)group;
                var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),row);
                if(!state.isAir()) for(long pos:row.getLongArray("Positions")) site.remember(BlockPos.of(pos),state);
            }
            result.sites.put(site.roof,site);
        }
        return result;
    }
}
