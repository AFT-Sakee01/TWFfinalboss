package dev.twf.finalboss.boss;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Dimension-local reservations survive entity chunk unloads. Each occupant owns
 *  its own slot, so losing a partner never refills half a patrol. */
final class GarrisonData extends SavedData {
    static final class Post {
        final GarrisonSite site;
        final UUID[] occupants;
        int dead;
        long cleared=-1;
        boolean vacated,waiting,awakened;

        Post(GarrisonSite site) {
            this.site=site;
            occupants=new UUID[site.kinds().size()];
        }
        boolean available(int i) { return occupants[i]==null && (dead & (1<<i))==0; }
        int slot(UUID uuid) {
            for(int i=0;i<occupants.length;i++) if(uuid.equals(occupants[i])) return i;
            return -1;
        }
    }
    final Map<Long,Post> posts=new HashMap<>();
    // Runtime indexes belong to this level and are rebuilt as entities enter.
    final Map<UUID,GarrisonMob> loaded=new HashMap<>();
    final Map<UUID,BlockPos> knights=new HashMap<>();
    final Set<Long> pending=new HashSet<>();
    // A derived index. The complete, one-time victory record lives in the
    // original post, including worlds saved before the first seal was broken.
    final Map<BlockPos,Integer> seals=new HashMap<>();
    final Map<BlockPos,Set<BlockPos>> inspected=new HashMap<>();
    record Survey(long expires,List<GarrisonSite> sites) {}
    final Map<Long,Survey> surveys=new HashMap<>();

    static GarrisonData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(GarrisonData::new,(tag,lookup)->new GarrisonData(tag)),"twffinalboss_garrison");
    }
    private GarrisonData() {}
    GarrisonData(CompoundTag tag) {
        for(Tag item:tag.getList("Posts",Tag.TAG_COMPOUND)) {
            CompoundTag row=(CompoundTag)item;
            GarrisonSite site=GarrisonSite.read(row);
            if(site==null) continue;
            Post post=new Post(site);
            for(int i=0;i<post.occupants.length;i++)
                if(row.hasUUID("Mob"+i)) post.occupants[i]=row.getUUID("Mob"+i);
            post.dead=row.getInt("Dead");
            post.cleared=row.getLong("Cleared");
            post.vacated=row.getBoolean("Vacated");
            post.waiting=row.getBoolean("Waiting");
            post.awakened=row.getBoolean("Awakened");
            posts.put(site.id(),post);
            if(site.seal()!=0 && post.cleared>=0) seals.merge(site.castle(),site.seal(),(a,b)->a|b);
            if(post.waiting || post.cleared>=0 && !site.elite() && !post.vacated) pending.add(site.id());
        }
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag rows=new ListTag();
        for(Post post:posts.values()) {
            var row=post.site.save();
            for(int i=0;i<post.occupants.length;i++)
                if(post.occupants[i]!=null) row.putUUID("Mob"+i,post.occupants[i]);
            row.putInt("Dead",post.dead);
            row.putLong("Cleared",post.cleared);
            row.putBoolean("Vacated",post.vacated);
            row.putBoolean("Waiting",post.waiting);
            if(post.awakened) row.putBoolean("Awakened",true);
            rows.add(row);
        }
        tag.put("Posts",rows);
        return tag;
    }
}
