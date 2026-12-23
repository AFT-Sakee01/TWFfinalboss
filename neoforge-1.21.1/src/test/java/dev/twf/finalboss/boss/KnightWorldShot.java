package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Server thread only, in the smoke test's disposable Twilight Forest. */
final class KnightWorldShot {
    private static final TicketType<BlockPos> TOWER=TicketType.create("knight_recording",Comparator.comparingLong(BlockPos::asLong));
    private static final Set<String> WOODS=Set.of("forest","dense_forest","enchanted_forest","firefly_forest");
    private final BlockPos gazebo;
    private ServerPlayer observer;
    private ServerLevel level;
    private Vec3 home, canopy;
    private boolean flying;
    private float yaw,pitch;
    private ApocalypseKnight boss;
    private FakePlayer pilot;

    KnightWorldShot(BlockPos gazebo) { this.gazebo=gazebo; }

    // Check the biome source first. Generate terrain only at likely forest sites, never along the search path.
    private Vec3 overlook() {
        int probes=0;
        Vec3 best=null;
        int score=-1;
        for (int distance=256;distance<=1536;distance+=96) for (int i=0;i<24;i++) {
            double a=i*Math.PI/12;
            int x=((gazebo.getX()+(int)(Math.cos(a)*distance)) & ~15)+8;
            int z=((gazebo.getZ()+(int)(Math.sin(a)*distance)) & ~15)+8;
            var biome=level.getUncachedNoiseBiome(x>>2,10,z>>2).unwrapKey().orElseThrow().location();
            if (!WOODS.contains(biome.getPath())) continue;
            level.getChunk(x>>4,z>>4); // Level.getHeight returns min build height for an unloaded chunk.
            int top=level.getMinBuildHeight(), leaves=0;
            for (int dx=-7;dx<=7;dx+=2) for (int dz=-7;dz<=7;dz+=2) {
                int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,x+dx,z+dz);
                top=Math.max(top,y);
                if (level.getBlockState(new BlockPos(x+dx,y-1,z+dz)).is(BlockTags.LEAVES)) leaves++;
            }
            if (leaves>score && top>level.getMinBuildHeight() && top<level.getMaxBuildHeight()-30) {
                score=leaves;
                best=new Vec3(x+.5,Math.max(top,level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)),z+.5);
            }
            if (best!=null && (score>=15 || ++probes>=5)) return best;
        }
        if (best==null) throw new IllegalStateException("Cannot find a forest canopy");
        return best;
    }

    static float heading(int id) {
        return switch (id) {
            case 203 -> 177; case 207 -> 155; case 200 -> 98; case 201 -> 196;
            case 202 -> 222; case 204 -> 136; case 205 -> 250; default -> 178;
        };
    }

    ApocalypseKnight start(ServerPlayer p,int id,int scene) {
        if (observer==null) {
            if (!p.blockPosition().closerThan(gazebo,21)) throw new IllegalStateException("Missing castle start");
            observer=p; level=p.serverLevel();
            home=p.position(); flying=p.getAbilities().flying; yaw=p.getYRot(); pitch=p.getXRot();
            level.getChunkSource().addRegionTicket(TOWER,new ChunkPos(gazebo),5,gazebo,true);
            canopy=overlook();
        }
        if (observer!=p || p.serverLevel()!=level || boss!=null) throw new IllegalStateException("Unexpected observer");
        Vec3 spot=canopy.add(0,id==207?.8:2.5+scene%3*1.3,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.connection.teleport(spot.x,spot.y,spot.z,heading(id),-14);
        p.getAbilities().flying=true;
        p.onUpdateAbilities();
        pilot=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"EchoPilot"));
        pilot.setPos(home);
        pilot.setOnGround(true);
        if (TowerEvents.start(pilot,gazebo,id)!=1) throw new IllegalStateException("Unable to launch echo "+id);
        boss=level.getEntitiesOfClass(ApocalypseKnight.class,new AABB(gazebo).inflate(64),
                k->k.team().contains(pilot)).stream().findFirst().orElseThrow();
        pilot.setPos(boss.center().add(0,0,3)); // Fake network handlers need not implement teleportation.
        if (boss.countdown<=0 || boss.team().contains(p) || p.distanceToSqr(boss)<120*120)
            throw new IllegalStateException("Echo must be filmed outside the encounter");
        if ((scene&1)!=0) boss.rotation.phase=3;
        LogUtils.getLogger().info("Knight world shot {} phase {} distant observer {} at {} blocks, biome {}",
                id,boss.rotation.phase,spot,Math.round(p.distanceTo(boss)),level.getBiome(p.blockPosition()).unwrapKey());
        return boss;
    }

    void stop(boolean last) {
        try {
            if (boss!=null) boss.discard();
            if (pilot!=null) pilot.discard();
            boss=null;
            pilot=null;
        } finally {
            if (last && level!=null) {
                level.getChunkSource().removeRegionTicket(TOWER,new ChunkPos(gazebo),5,gazebo,true);
                if (observer.level()==level && !observer.isRemoved()) {
                    observer.connection.teleport(home.x,home.y,home.z,yaw,pitch);
                    observer.getAbilities().flying=flying;
                    observer.onUpdateAbilities();
                }
                level=null;
            }
        }
    }
}
