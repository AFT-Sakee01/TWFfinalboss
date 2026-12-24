package dev.twf.finalboss.boss;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import static dev.twf.finalboss.boss.GarrisonKind.*;
import static java.lang.Math.*;

/** Survey the actual generated floors. Blueprint boxes can include solid rock,
 *  broken staircases, missing foundations and even entirely uncarved rooms. */
final class GarrisonSites {
    private record Part(String type,BoundingBox box) {
        BlockPos base() { return box.getCenter().atY(box.minY()); }
    }
    private final ServerLevel level;
    private final StructureStart start;
    private final BlockPos visitor;
    private final List<Part> parts=new ArrayList<>();
    private final List<GarrisonSite> sites=new ArrayList<>();
    private final Set<Long> occupied=new HashSet<>();
    private BlockPos roof;

    GarrisonSites(ServerLevel level,StructureStart start,BlockPos visitor) {
        this.level=level;
        this.start=start;
        this.visitor=visitor;
        for(var piece:start.getPieces()) {
            var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if(key==null || !key.getNamespace().equals("twilightforest")) continue;
            Part part=new Part(key.getPath(),piece.getBoundingBox());
            parts.add(part);
            if(part.type.equals("tffcbogaz")) roof=part.base();
        }
    }

    private boolean near(Part part) {
        return visitor==null || part.box.inflatedBy(33).isInside(visitor);
    }
    private boolean loaded(Part part) {
        var b=part.box;
        return level.hasChunksAt(b.minX(),b.minZ(),b.maxX(),b.maxZ());
    }
    List<GarrisonSite> survey() {
        if(roof==null || TowerEvents.castleClosed(level,roof)) return List.of();
        var ruins=parts.stream().filter(p->p.type.equals("tffcdamt") || p.type.equals("tffcwrt")).toList();
        boolean dungeon=parts.stream().anyMatch(p->p.type.startsWith("tffcdun") && near(p));
        if(dungeon || parts.stream().anyMatch(p->p.type.equals("tffcmain") && near(p))) seals(dungeon);
        if(dungeon) foundry();
        for(var p:parts) {
            if(!near(p) || !loaded(p) || occupied.contains(p.base().asLong())) continue;
            int y=p.box.minY();
            switch(p.type) {
                case "tffclato" -> {
                    if(!place(p,y+1,5,5,4,SPIDER)) {
                        // The north-east gallery is below the main roof. Never
                        // search the other corner relays or their upper floors.
                        for(var main:parts) if(main.type.equals("tffcmain") && loaded(main)) {
                            var c=main.base();
                            var ne=new Part("gallery",new BoundingBox(c.getX()+1,c.getY(),c.getZ()-17,
                                    c.getX()+17,c.getY()+16,c.getZ()-1));
                            if(!place(ne,c.getY()+1,5,5,4,SPIDER)) place(ne,c.getY()+9,5,5,4,SPIDER);
                            break;
                        }
                    }
                }
                case "tffcbelto" -> {
                    // The bridge lands eight blocks above the lower chamber.
                    // A brick seam can divide the 19-wide base into long halls.
                    boolean upper=place(p,y+9,6,6,4,BELL);
                    if(upper) place(p,y+1,2,2,3,BEETLE);
                    else {
                        if(!place(p,y+1,6,6,4,BELL) && !place(p,y+1,3,7,4,BELL))
                            place(p,y+1,7,3,4,BELL);
                        place(p,y+9,2,2,3,BEETLE);
                    }
                }
                case "tffcenboto" -> place(p,y+1,2,2,3,GUARD);
                case "tffcensito","tffcento" -> place(p,y+1,2,2,3,GUARD,MOTH);
                case "tffcsito" -> {
                    boolean border=ruins.stream().anyMatch(r->r.base().distSqr(p.base())<36*36);
                    if(border && place(p,y+1,3,3,3,HOUND)) break;
                    int floor=y+1;
                    if(!place(p,floor,2,2,3,RAVEN) && y+12<p.box.maxY()) place(p,y+9,2,2,3,RAVEN);
                }
                case "tffcdamt","tffcwrt" -> {
                    for(int feet=y+1;feet+3<p.box.maxY();feet+=8)
                        if(place(p,feet,5,5,3,HOUND,HOUND) || place(p,feet,3,3,3,HOUND)) break;
                }
                case "tffcdunr31" -> place(p,y,4,4,4,BEETLE,MOTH);
            }
        }
        return List.copyOf(sites);
    }

    private void seals(boolean dungeon) {
        var data=GarrisonData.get(level);
        List<GarrisonKind> missing=new ArrayList<>();
        for(var kind:List.of(GOLEM,JAILER,BEAST)) {
            var post=data.posts.get(eliteId(kind));
            if(post==null) missing.add(kind);
            else sites.add(post.site);
        }
        if(missing.isEmpty()) return;
        var cells=new ArrayList<GarrisonSeals.Cell>();
        int upper=parts.stream().filter(p->p.type.equals("tffcdunr31")).mapToInt(p->p.box.minY())
                .max().orElse(Integer.MIN_VALUE);
        int total=0;
        var inspected=data.inspected.computeIfAbsent(roof,k->new HashSet<>());
        for(var p:parts) {
            boolean main=p.type.equals("tffcmain");
            if(!main && !(dungeon && (p.type.equals("tffcdunr31") || p.type.equals("tffcdunex")
                    || p.type.equals("tffcdunen")))) continue;
            boolean first=p.type.equals("tffcdunr31") && p.box.minY()==upper;
            if(first) total++;
            var c=main ? new BlockPos(p.box.minX()+18,p.box.minY()+1,p.box.minZ()+18) : p.base();
            int r=main?6:8;
            if(!level.hasChunksAt(c.offset(-r-1,0,-r-1),c.offset(r+1,0,r+1))) continue;
            if(first) inspected.add(p.base());
            var cell=GarrisonSeals.cell(level,c,r);
            if(cell==null) continue;
            // Preserve existing elites in upgraded saves. A common patrol can
            // yield the room if it was the only surviving cage of this colour.
            boolean claimed=false,patrol=false;
            for(var old:data.posts.values()) if(old.site.castle().equals(roof) && old.site.room().intersects(cell.room())) {
                if(old.site.elite()) claimed=true;
                else patrol=true;
            }
            if(!claimed) cells.add(cell.rank((main?1000:first?150:0)+(c.getY()==upper?40:0)-(patrol?400:0)));
        }
        cells.sort(Comparator.comparingInt(GarrisonSeals.Cell::score).reversed());
        for(boolean projection:new boolean[]{false,true}) for(var kind:missing) {
            if(sites.stream().anyMatch(s->s.seal()==kind.seal())) continue;
            // Do not mistake an unloaded floor for a missing colour. Only after
            // surveying the whole upper floor can a spare cell host a projection.
            if(projection && (kind==GOLEM || total==0 || inspected.size()<total)) continue;
            var cell=GarrisonSeals.select(cells,sites,kind,projection,upper);
            if(cell!=null)
                sites.add(cell.site(roof,eliteId(kind),kind,projection));
        }
    }

    private void foundry() {
        // Once an annex has been selected it stays assigned to that elite.
        // Loading more distant rooms must not displace a second patrol.
        if(visitor!=null) {
            var saved=GarrisonData.get(level).posts.get(eliteId(FORGE));
            if(saved!=null) {
                sites.add(saved.site);
                return;
            }
        }
        List<BoundingBox> rooms=new ArrayList<>();
        Part forge=null,exit=null;
        for(Part p:parts) {
            if(p.type.startsWith("tffcdun")) rooms.add(p.box);
            if(p.type.equals("tffcdunbor")) forge=p;
            if(p.type.equals("tffcdunex") && (exit==null || p.box.minY()>exit.box.minY())) exit=p;
        }
        // In some 4.3.2508 worlds the second stair is displaced by hundreds
        // of blocks. Use the same upper pink-door branch as CastleVisit.
        boolean connected=forge!=null && (exit==null || CastleVisit.nextRoom(exit.box,forge.box,rooms)!=null);
        if(connected) {
            if(!loaded(forge)) return;
            for(int drop=0;drop<=3;drop++) if(place(forge,forge.box.minY()-drop,7,7,5,FORGE)) return;
        }
        if(exit==null) return;
        final Part door=exit;
        var alternatives=parts.stream().filter(p->p==door || p.type.equals("tffcdunr31")
                        && p.box.minY()==door.box.minY() && CastleVisit.nextRoom(p.box,door.box,rooms)!=null)
                .sorted(Comparator.comparingDouble(p->p.base().distSqr(door.base()))).toList();
        for(int r:new int[]{7,5}) for(var p:alternatives)
            if(loaded(p) && place(p,p.box.minY(),r,r,5,FORGE)) return;
    }

    private boolean place(Part p,int feet,int rx,int rz,int height,GarrisonKind... kinds) {
        var b=p.box;
        if(feet+height>b.maxY() || feet<level.getMinBuildHeight()+1 || feet+height>level.getMaxBuildHeight())
            return false;
        // The outer seven blocks of a dungeon room lie beyond its force fields.
        int border=p.type.equals("tffcdunr31") || p.type.equals("tffcdunex") ? 8 : 1;
        int left=b.minX()+border, right=b.maxX()-border, top=b.minZ()+border, bottom=b.maxZ()-border;
        if(right-left<2*rx || bottom-top<2*rz) return false;
        // Consecutive walkable columns by row. Each block is checked once,
        // even if every possible centre is obstructed.
        int[] runs=new int[right-left+1];
        var pos=new BlockPos.MutableBlockPos();
        BlockPos center=null;
        double best=Double.POSITIVE_INFINITY;
        var mid=b.getCenter().atY(feet);
        for(int z=top;z<=bottom;z++) {
            int width=0;
            for(int x=left;x<=right;x++) {
                int i=x-left;
                runs[i]=column(level,pos.set(x,feet,z),height,true)?runs[i]+1:0;
                width=runs[i]>=2*rz+1 ? width+1 : 0;
                if(width<2*rx+1) continue;
                double distance=mid.distSqr(pos.set(x-rx,feet,z-rz));
                if(distance<best) {
                    center=pos.immutable();
                    best=distance;
                }
            }
        }
        if(center==null) return false;
        // Underground blueprint boxes sometimes contain untouched caves or
        // forests. Only the excavated forge has a natural stone floor.
        if(!p.type.equals("tffcdunbor")) {
            var floor=BuiltInRegistries.BLOCK.getKey(level.getBlockState(center.below()).getBlock());
            if(!floor.getNamespace().equals("twilightforest") || !floor.getPath().contains("castle")) return false;
        }
        if(abs(center.getX()-roof.getX())<=31 && abs(center.getZ()-roof.getZ())<=31 && feet>=roof.getY()-4)
            return false;
        if(kinds[0]==RAVEN && !embrasure(b,feet)) kinds[0]=GUARD;
        List<BlockPos> homes=new ArrayList<>();
        if(kinds.length==2) {
            int spread=rx>=4 ? 2 : 1;
            homes.add(center.west(spread));
            homes.add(center.east(spread));
        } else if(kinds[0]==SPIDER) homes.add(center.east(2));
        else if(kinds[0]==FORGE) {
            // Keep the moulds and the entrance clear. A diagonal also leaves
            // the centre free for the six existing projected weapons.
            int dx=min(5,rx-1), dz=min(5,rz-1);
            BlockPos home=null;
            for(int sx:new int[]{1,-1}) for(int sz:new int[]{1,-1}) {
                var q=center.offset(dx*sx,0,dz*sz);
                if(q.distSqr(mid)<25 || nearDoor(q,b)) continue;
                home=q;
            }
            if(home==null) return false;
            homes.add(home);
        } else homes.add(center);
        for(BlockPos home:homes) if(!level.getBlockState(home).isAir()) return false;
        long id=kinds[0].elite()?eliteId(kinds[0]):mid.asLong();
        int margin=kinds[0].elite()?4:3;
        var room=new BoundingBox(max(left,center.getX()-rx-margin),feet-1,max(top,center.getZ()-rz-margin),
                min(right,center.getX()+rx+margin),feet+3,min(bottom,center.getZ()+rz+margin));
        var site=new GarrisonSite(roof,id,center,rx,rz,height,room,List.of(kinds),List.copyOf(homes));
        if(sites.stream().anyMatch(s->s.id()==id || s.room().intersects(room))) return false;
        sites.add(site);
        occupied.add(p.base().asLong());
        return true;
    }

    // These Y values are outside the dimension. Permanently assign one key per
    // start chunk and role, independent of chosen room or enum declaration order.
    private long eliteId(GarrisonKind kind) {
        int key=switch(kind) {
            case SPIDER -> -1019;
            case BELL -> -1018;
            case FORGE -> -1017;
            case GOLEM -> -1016;
            case JAILER -> -1015;
            case BEAST -> -1014;
            default -> throw new IllegalArgumentException("Not an elite: "+kind);
        };
        var chunk=start.getChunkPos();
        return BlockPos.asLong(chunk.getMiddleBlockX(),key,chunk.getMiddleBlockZ());
    }

    private boolean nearDoor(BlockPos home,BoundingBox b) {
        for(var p:BlockPos.betweenClosed(home.offset(-6,0,-6),home.offset(6,0,6)))
            if(b.isInside(p) && p.distSqr(home)<49 && door(p)) return true;
        return false;
    }
    private boolean door(BlockPos pos) {
        var key=BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
        return key.getPath().endsWith("_castle_door");
    }
    // Closed colour doors are also cover. Require solid jambs and a real
    // landing on the inside, never aim a raven at a missing wall or a shaft.
    private boolean embrasure(BoundingBox b,int feet) {
        for(Direction d:Direction.Plane.HORIZONTAL) {
            int distance=d.getAxis()==Direction.Axis.X ? b.getXSpan()/2 : b.getZSpan()/2;
            var wall=b.getCenter().atY(feet+1).relative(d,distance);
            for(int offset=-2;offset<=2;offset++) {
                var p=wall.relative(d.getClockWise(),offset);
                if(!door(p) && !level.getBlockState(p).isAir()) continue;
                var a=p.relative(d.getClockWise(),2);
                var c=p.relative(d.getCounterClockWise(),2);
                if(!b.isInside(a) || !b.isInside(c)) continue;
                if(level.getBlockState(a).isCollisionShapeFullBlock(level,a)
                        && level.getBlockState(c).isCollisionShapeFullBlock(level,c)
                        && column(level,p.relative(d.getOpposite()).below(),2,true)) return true;
            }
        }
        return false;
    }

    static boolean clear(ServerLevel level,BlockPos feet,int rx,int rz,int h) {
        if(rx<0 || rz<0 || h<1 || feet.getY()<=level.getMinBuildHeight()
                || feet.getY()+h>level.getMaxBuildHeight()) return false;
        var a=feet.offset(-rx,0,-rz);
        var b=feet.offset(rx,0,rz);
        if(!level.hasChunksAt(a,b)) return false;
        for(var p:BlockPos.betweenClosed(a,b)) if(!column(level,p,h,false)) return false;
        return true;
    }

    static boolean column(ServerLevel level,BlockPos feet,int height,boolean castle) {
        if(!level.getWorldBorder().isWithinBounds(feet)) return false;
        var floor=feet.below();
        var state=level.getBlockState(floor);
        if(!state.isCollisionShapeFullBlock(level,floor) || !state.getFluidState().isEmpty()
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE) || state.is(Blocks.POWDER_SNOW)) return false;
        var path=BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if(path.contains("thorn") || path.endsWith("_force_field") || path.endsWith("_door")) return false;
        if(castle && !(path.contains("castle") && path.endsWith("brick")
                || path.endsWith("deadrock") || state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE))) return false;
        for(int i=0;i<height;i++) {
            var p=feet.above(i);
            var air=level.getBlockState(p);
            // Two original WIP markers stand in the middle of viable floors.
            if(!air.isAir() && !(air.is(BlockTags.SIGNS) && air.getFluidState().isEmpty()
                    && air.getCollisionShape(level,p).isEmpty())) return false;
        }
        return true;
    }
}
