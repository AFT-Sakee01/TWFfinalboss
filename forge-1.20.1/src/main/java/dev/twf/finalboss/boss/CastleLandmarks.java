package dev.twf.finalboss.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** Indexed from this castle's own start. No block scans or loading of distant towers. */
final class CastleLandmarks {
    private final List<BoundingBox> bridges=new ArrayList<>(), towers=new ArrayList<>(), rooms=new ArrayList<>();
    private Vec3 bell;
    List<BoundingBox> bridges() { return bridges; }
    List<BoundingBox> towers() { return towers; }
    List<BoundingBox> rooms() { return rooms; }
    Vec3 bell() { return bell; }

    void include(String path, BoundingBox box) {
        switch(path) {
            case "tffcbri" -> bridges.add(box);
            case "tffcbelto" -> {
                towers.add(box);
                bell=CastleVisit.floor(box,9).add(0,4.1,0);
            }
            case "tffcsito","tffcento","tffcensito","tffcenboto","tffcdamt","tffcwrt" -> towers.add(box);
            case "tffcdunr31","tffcdunen","tffcdunex","tffcdunbor","tffcdunst" -> rooms.add(box);
        }
    }

    boolean inDungeon(BlockPos pos) {
        for(var room:rooms) if(room.isInside(pos)) return true;
        return false;
    }
}
