package dev.twf.finalboss.boss;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Follow an inward front from the outer keeps to the bell, then break the crown.
 * Only actual TF structure components are eligible, never the surrounding flight volume. */
final class CastleCollapse {
    record Part(int x0,int y0,int z0,int x1,int y1,int z1,int role) {
        Part(BoundingBox b,String piece) {
            this(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ(),CastleFracture.role(piece));
        }
        int[] bounds() { return new int[]{x0,y0,z0,x1,y1,z1,role}; }
        boolean covers(int x,int z) { return x>=x0-3 && x<=x1+3 && z>=z0-3 && z<=z1+3; }
        boolean overlaps(ChunkPos c) {
            return x1+3>=c.getMinBlockX() && x0-3<=c.getMaxBlockX() && z1+3>=c.getMinBlockZ() && z0-3<=c.getMaxBlockZ();
        }
        boolean inside(int x,int y,int z) {
            return x>=x0 && x<=x1 && z>=z0 && z<=z1 && y>=y0-1 && y<=y1+2;
        }
        boolean allows(int x,int y,int z,int kind) {
            return switch(kind) {
                case 1 -> covers(x,z) && y<=y1+22; // conical roof and load-bearing columns
                case 2 -> inside(x,y,z);
                case 3 -> role==CastleFracture.THORNS && covers(x,z) && y<=y1+8;
                default -> false;
            };
        }
    }
    private static int kind(BlockState state) {
        if(!CastleRuin.material(state)) return 0;
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(id.getNamespace().equals("minecraft")) return 2;
        if(id.getPath().endsWith("_thorns")) return 3;
        return id.getPath().endsWith("_force_field") || id.getPath().endsWith("_castle_door")?4:1;
    }
    private static boolean barrier(BlockState state) { return kind(state)==4; }
    // Never request a chunk while surveying. Bridge supports use loaded sections only.
    static void scan(ServerLevel level,LevelChunk chunk,CastleRuin.Site site,LongArrayList out) {
        var cp=chunk.getPos();
        Part[] local=site.parts.stream().filter(p->p.overlaps(cp)).toArray(Part[]::new);
        int[] skyline=null;
        int floor=CastleFracture.floor(site.roof);
        int bottom=floor-2;
        for(var p:local) bottom=min(bottom,p.y0-1);
        var sections=chunk.getSections();
        var kinds=new IdentityHashMap<BlockState,Integer>();
        for(int i=sections.length-1;i>=0;i--) {
            int base=chunk.getSectionYFromSectionIndex(i)<<4;
            if(base+15<bottom) break;
            var section=sections[i];
            // Reject solid basement sections from the palette without traversing their blocks.
            boolean buried=base+15<=floor-3;
            if(section.hasOnlyAir() || !section.maybeHas(buried?CastleCollapse::barrier:CastleRuin::material)) continue;
            if(!buried && skyline==null) skyline=CastleFracture.profile(level,site,cp,local);
            for(int dy=15;dy>=0 && base+dy>=bottom;dy--) for(int dz=0;dz<16;dz++) for(int dx=0;dx<16;dx++) {
                var state=section.getBlockState(dx,dy,dz);
                if(state.isAir()) continue;
                int type=kinds.computeIfAbsent(state,CastleCollapse::kind);
                if(type==0) continue;
                int x=cp.getMinBlockX()+dx,y=base+dy,z=cp.getMinBlockZ()+dz;
                if(type!=4 && (y<=floor-3 || y<=skyline[dz*16+dx])) continue;
                for(var part:local) if(type==4?part.inside(x,y,z):part.allows(x,y,z,type)) {
                    out.add(BlockPos.asLong(x,y,z));
                    break;
                }
            }
        }
    }

    // The generator places three labelled signs. Do not remove other block entities.
    static void signs(ServerLevel level,LevelChunk chunk,List<Part> parts) {
        for(var p:List.copyOf(chunk.getBlockEntitiesPos())) {
            if(!(chunk.getBlockEntity(p) instanceof SignBlockEntity sign) || !sign.getBlockState().is(Blocks.OAK_SIGN)) continue;
            if(parts.stream().noneMatch(a->a.inside(p.getX(),p.getY(),p.getZ()))) continue;
            var text=sign.getFrontText();
            String first=text.getMessage(1,false).getString(),second=text.getMessage(2,false).getString();
            if(first.equals("Parkour area 1") && second.equals("Unique monster?") ||
                    first.equals("Parkour area 2") && second.equals("mini-boss 1") ||
                    first.equals("Mini-boss 2") && second.equals("Gives talisman"))
                level.setBlock(p,Blocks.AIR.defaultBlockState(),CastleRuin.FLAGS);
        }
    }

    private final ServerLevel level;
    private final CastleRuin data;
    private final CastleRuin.Site site;
    private final BlockPos roof;
    private final LongArrayList[] waves=new LongArrayList[LastJudgment.DURATION];
    private final LongArrayList scan=new LongArrayList();
    private final LongArrayList lastFooting=new LongArrayList();
    private int due,removed,peak;
    private double reach=55;

    CastleCollapse(TowerArena arena) {
        level=arena.level;
        roof=BlockPos.containing(arena.sites[0]);
        data=CastleRuin.get(level);
        site=data.begin(roof,arena.pieces);
        for(var part:site.parts) {
            reach=max(reach,hypot(max(abs(part.x0-roof.getX()),abs(part.x1-roof.getX())),
                    max(abs(part.z0-roof.getZ()),abs(part.z1-roof.getZ()))));
            for(int x=(part.x0-3)>>4;x<=(part.x1+3)>>4;x++)
                for(int z=(part.z0-3)>>4;z<=(part.z1+3)>>4;z++) site.pending.add(ChunkPos.asLong(x,z));
        }
        survey();
    }
    private void survey() {
        for(long key:site.pending) if(CastleRuin.loaded(level,key)!=null) scan.add(key);
    }
    private int moment(long pos) {
        int x=BlockPos.getX(pos)-roof.getX(),z=BlockPos.getZ(pos)-roof.getZ();
        int y=BlockPos.getY(pos)-roof.getY();
        double r=hypot(x,z);
        double depth=clamp((24-y)/116.);
        int jitter=floorMod(x*73+z*109+y*17,11);
        if(BlockPos.getY(pos)<=CastleFracture.floor(roof)-3) return 12+jitter*5;
        if(r>36) return (int)(295*clamp((reach-r)/(reach-36))+depth*75)+jitter;
        return (int)(366+155*(1-r/36)+depth*52)+jitter;
    }
    private static double clamp(double v) { return max(0,min(1,v)); }
    private void schedule(int age) {
        if(scan.isEmpty() && age%40==0) survey();
        var found=new LongArrayList();
        for(int i=0;i<2 && !scan.isEmpty();i++) {
            long key=scan.removeLong(scan.size()-1);
            var chunk=CastleRuin.loaded(level,key);
            if(chunk==null) continue;
            found.clear();
            scan(level,chunk,site,found);
            site.pending.remove(key);
            for(int j=0;j<found.size();j++) {
                long pos=found.getLong(j);
                // Keep a 3x3 ledge for players who leave or disconnect while a wipe is
                // still possible. It breaks with the final blow, never on a failed run.
                if(BlockPos.getY(pos)==roof.getY()-1 && abs(BlockPos.getX(pos)-roof.getX())<=1 &&
                        abs(BlockPos.getZ(pos)-roof.getZ()-13)<=1) {
                    lastFooting.add(pos);
                    continue;
                }
                int when=max(max(0,age),moment(pos));
                if(waves[when]==null) waves[when]=new LongArrayList();
                waves[when].add(pos);
            }
        }
    }
    void step(ApocalypseKnight k,int age) {
        schedule(age);
        if(age<0) return;
        if(age==0) {
            site.clearing=true;
            GarrisonSpawns.clearEnemies(level,site);
            k.say("终钟已响，外堡正在坍塌！保持飞行，存活 30 秒。");
        }
        if(age==360) k.say("主塔即将崩塌，远离正在破裂的塔面！");
        int budget=512;
        int before=removed;
        BlockPos effect=null;
        while(due<=age && budget>0) {
            var wave=waves[due];
            if(wave==null || wave.isEmpty()) { waves[due++]=null; continue; }
            BlockPos p=BlockPos.of(wave.removeLong(wave.size()-1));
            long key=ChunkPos.asLong(p.getX()>>4,p.getZ()>>4);
            LevelChunk chunk=CastleRuin.loaded(level,key);
            if(chunk==null) { site.pending.add(key); continue; }
            BlockState state=chunk.getBlockState(p);
            if(!CastleRuin.material(state)) continue;
            budget--;
            if(level.setBlock(p,Blocks.AIR.defaultBlockState(),CastleRuin.FLAGS)) {
                site.remember(p,state);
                data.setDirty();
                removed++;
                if(effect==null || p.getY()>effect.getY()) effect=p;
            }
        }
        peak=max(peak,removed-before);
        if(effect!=null && age%10==0) {
            Vec3 pos=Vec3.atCenterOf(effect);
            k.fx().crash(pos.add(0,4,0),pos,age<360?0xa794ff:0xffbd6e,10);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
                    Blocks.CRACKED_STONE_BRICKS.defaultBlockState()),pos.x,pos.y,pos.z,10,2,1,2,.24);
            level.sendParticles(ParticleTypes.POOF,pos.x,pos.y,pos.z,5,2.4,1.2,2.4,.09);
            if(age%20==0) level.playSound(null,effect,SoundEvents.DEEPSLATE_BREAK,SoundSource.BLOCKS,3,.55f);
            if(age%60==0) for(var player:k.team()) k.soundAtEar(player,SoundEvents.GENERIC_EXPLODE,.58f);
        }
    }
    void victory() {
        // Also catch roaming hostiles that crossed into a room during the last volley.
        GarrisonSpawns.clearEnemies(level,site);
        for(long pos:lastFooting) {
            BlockPos p=BlockPos.of(pos);
            if(CastleRuin.material(level.getBlockState(p))) level.setBlock(p,Blocks.AIR.defaultBlockState(),CastleRuin.FLAGS);
        }
        // Never synchronously generate the far side of a castle on the victory tick.
        // Keep unfinished chunks in the save until their first loaded sweep completes.
        for(var wave:waves) if(wave!=null) for(long pos:wave)
            site.pending.add(ChunkPos.asLong(BlockPos.getX(pos)>>4,BlockPos.getZ(pos)>>4));
        for(long key:site.undo.keySet()) {
            var chunk=CastleRuin.loaded(level,key);
            if(chunk!=null) signs(level,chunk,site.parts);
            else site.pending.add(key);
        }
        var center=Vec3.atBottomCenterOf(roof);
        for(var stand:level.getEntitiesOfClass(ArmorStand.class,new AABB(roof).inflate(1,3,1))) {
            if(!stand.isMarker() || !stand.isInvisible() || !stand.isNoGravity() || !stand.isCustomNameVisible()) continue;
            Vec3 rel=stand.position().subtract(center);
            if(rel.horizontalDistanceSqr()<.01 && (abs(rel.y-.7)<.02 || abs(rel.y-1)<.02 ||
                    abs(rel.y-1.3)<.02 || abs(rel.y-2.3)<.02)) stand.discard();
        }
        site.landing=RuinLanding.find(level,roof);
        int rubble=CastleRubble.scatter(level,site);
        site.safeUntil=level.getGameTime()+120;
        data.settle(site,true);
        GarrisonSpawns.retire(level,roof);
        if(site.landing!=null) RuinLanding.rescue(level,roof,site.landing);
        com.mojang.logging.LogUtils.getLogger().info("Castle at {} defeated, {} blocks broken, peak {} per tick, {} pieces of rubble, {} chunks pending",roof,removed,peak,rubble,site.pending.size());
    }
    void abort() {
        if(site.active) data.settle(site,false);
    }
}
