package dev.twf.finalboss.boss;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** A surveyed pad and the surrounding room. Heights are measured from feet,
 *  not from the solid floor. A room can include space outside the safe pad. */
record GarrisonSite(BlockPos castle,long id,BlockPos center,int rx,int rz,int height,
                    BoundingBox room,List<GarrisonKind> kinds,List<BlockPos> homes,boolean projected) {
    GarrisonSite(BlockPos castle,long id,BlockPos center,int rx,int rz,int height,
                 BoundingBox room,List<GarrisonKind> kinds,List<BlockPos> homes) {
        this(castle,id,center,rx,rz,height,room,kinds,homes,false);
    }
    int radius() { return Math.min(rx,rz); }
    boolean elite() { return kinds.get(0).elite(); }
    int seal() { return kinds.get(0).seal(); }
    boolean contains(BlockPos p) { return room.isInside(p); }

    CompoundTag save() {
        CompoundTag tag=new CompoundTag();
        tag.putLong("Castle",castle.asLong());
        tag.putLong("Id",id);
        tag.putLong("Center",center.asLong());
        tag.putIntArray("Pad",new int[]{rx,rz,height});
        tag.putIntArray("Room",new int[]{room.minX(),room.minY(),room.minZ(),room.maxX(),room.maxY(),room.maxZ()});
        tag.putInt("Count",kinds.size());
        if(projected) tag.putBoolean("Projected",true);
        for(int i=0;i<kinds.size();i++) {
            tag.putString("Kind"+i,kinds.get(i).name());
            tag.putLong("Home"+i,homes.get(i).asLong());
        }
        return tag;
    }

    static GarrisonSite read(CompoundTag tag) {
        int[] a=tag.getIntArray("Pad"),b=tag.getIntArray("Room");
        int count=tag.getInt("Count");
        if(a.length!=3 || b.length!=6 || count<1 || count>2) return null;
        var kinds=new java.util.ArrayList<GarrisonKind>();
        var homes=new java.util.ArrayList<BlockPos>();
        for(int i=0;i<count;i++) {
            kinds.add(GarrisonKind.valueOf(tag.getString("Kind"+i)));
            homes.add(BlockPos.of(tag.getLong("Home"+i)));
        }
        return new GarrisonSite(BlockPos.of(tag.getLong("Castle")),tag.getLong("Id"),
                BlockPos.of(tag.getLong("Center")),a[0],a[1],a[2],
                new BoundingBox(b[0],b[1],b[2],b[3],b[4],b[5]),List.copyOf(kinds),List.copyOf(homes),
                tag.getBoolean("Projected"));
    }
}
