package dev.twf.finalboss.boss;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** A tower without a saved entry always starts at full health. */
final class TowerCheckpoints extends SavedData {
    private final Set<Long> airborne=new HashSet<>();

    static TowerCheckpoints get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(TowerCheckpoints::new,(tag,lookup)->load(tag)),
                "twffinalboss_checkpoints");
    }
    static TowerCheckpoints load(CompoundTag tag) {
        var data=new TowerCheckpoints();
        for(long pos:tag.getLongArray("PhaseFour")) data.airborne.add(pos);
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("PhaseFour",airborne.stream().mapToLong(Long::longValue).toArray());
        return tag;
    }
    boolean contains(BlockPos roof) { return airborne.contains(roof.asLong()); }
    void set(BlockPos roof,boolean unlocked) {
        if(unlocked ? airborne.add(roof.asLong()) : airborne.remove(roof.asLong())) setDirty();
    }
}
