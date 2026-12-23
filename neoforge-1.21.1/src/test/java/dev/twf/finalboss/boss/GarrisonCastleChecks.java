package dev.twf.finalboss.boss;

import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/** Exercise the generator against actual Twilight Forest pieces before the original roof test starts. */
final class GarrisonCastleChecks {
    private GarrisonCastleChecks(){}
    static List<GarrisonMob> populate(GameTestHelper h,ServerLevel level,StructureStart start,BlockPos roof){
        var parts=Set.of("tffclato","tffcmain","tffcbelto","tffcenboto","tffcento","tffcensito","tffcsito",
                "tffcdamt","tffcwrt","tffcdunbor","tffcdunex","tffcdunr31","tffcdunen");
        for(var piece:start.getPieces()){
            var type=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if(type==null||!parts.contains(type.getPath()))continue;
            var b=piece.getBoundingBox();
            for(int x=b.minX()>>4;x<=(b.maxX()>>4);x++)for(int z=b.minZ()>>4;z<=(b.maxZ()>>4);z++)
                level.getChunk(x,z).postProcessGeneration();
        }
        var result=new ArrayList<GarrisonMob>();
        var seen=EnumSet.noneOf(GarrisonKind.class);
        var sites=GarrisonSpawns.sites(level,start);
        for(var site:sites){
            var p=site.center();
            h.assertTrue(site.castle().equals(roof),"Castle identity mismatch "+site);
            h.assertTrue(!p.closerThan(roof,32)||p.getY()<roof.getY()-4,"Encounter on the roof");
            h.assertTrue(GarrisonSite.read(site.save()).homes().equals(site.homes()),"Changed post on reload");
            h.assertTrue(GarrisonSites.clear(level,p,site.rx(),site.rz(),site.height()),"Unsafe computed post "+p);
            int n=GarrisonSpawns.spawn(level,site);
            h.assertTrue(n==site.kinds().size(),"Empty slot "+site+", spawned "+n);
            h.assertTrue(GarrisonSpawns.spawn(level,site)==0,"Duplicated a castle patrol");
            for(var mob:level.getEntitiesOfClass(GarrisonMob.class,new AABB(p).inflate(10),m->m.site()==site.id())){
                h.assertTrue(!mob.suspended()&&mob.home().equals(mob.blockPosition())&&mob.castle().equals(roof),
                        "Missing active home "+mob);
                if(mob.kind().elite())h.assertTrue(!seen.contains(mob.kind()),"Duplicated elite");
                if(site.seal()!=0)h.assertTrue(mob.sealed() && mob.isInvulnerable() && mob.projected()==site.projected()
                        && site.contains(mob.home()),"Missing visible sealed guard "+mob);
                seen.add(mob.kind());result.add(mob);
            }
        }
        LogUtils.getLogger().info("Garrison castle inspection: {} rooms, {} living guards, kinds {}",sites.size(),result.size(),seen);
        for(var s:sites)if(s.elite())LogUtils.getLogger().info("Garrison elite {} at {} floor {}x{} projection={}",s.kinds(),s.center(),s.rx()*2+1,s.rz()*2+1,s.projected());
        h.assertTrue(!result.isEmpty()&&seen.contains(GarrisonKind.SPIDER),"No ground-floor castle patrol");
        h.assertTrue(result.size()==sites.stream().mapToInt(s->s.kinds().size()).sum(),"Missing actual entity");
        return result;
    }
    static void suspended(GameTestHelper h,ServerLevel level,List<GarrisonMob> garrison){
        for(var m:garrison){
            h.assertTrue(m.suspended()&&!m.isPickable()&&!m.isPushable()&&m.isInvulnerable(),"Castle fight left a guard active "+m);
            var site=GarrisonData.get(level).posts.get(m.site()).site;
            h.assertTrue(GarrisonSpawns.spawn(level,site)==0,"Respawn during active knight fight");
        }
        LogUtils.getLogger().info("Garrison castle suspension passed for {} inhabitants",garrison.size());
    }
}
