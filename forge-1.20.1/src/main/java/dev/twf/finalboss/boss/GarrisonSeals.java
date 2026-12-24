package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static dev.twf.finalboss.boss.GarrisonKind.*;
import static java.lang.Math.*;

/** The original coloured walls stay intact. Only the owners of a real
 *  surveyed cell can grant passage across its one-block perimeter. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID)
final class GarrisonSeals {
    private GarrisonSeals() {}
    record Cell(GarrisonKind guard,BoundingBox room,BlockPos home,int pad,int score) {
        Cell rank(int n) { return new Cell(guard,room,home,pad,score+n); }
        GarrisonSite site(BlockPos roof,long id,GarrisonKind kind,boolean projected) {
            return new GarrisonSite(roof,id,home,pad,pad,3,room,List.of(kind),List.of(home),projected);
        }
    }

    static GarrisonKind field(ServerLevel level,BlockPos p) {
        var id=BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock());
        if(!id.getNamespace().equals("twilightforest")) return null;
        return switch(id.getPath()) {
            case "pink_force_field" -> GOLEM;
            case "blue_force_field" -> JAILER;
            case "green_force_field" -> BEAST;
            default -> null;
        };
    }

    static Cell cell(ServerLevel level,BlockPos c,int radius) {
        // A single stray pane, or an overlapping side wall from a neighbour,
        // must never qualify as a cell. Count separate faces as well as panes.
        int[] counts=new int[5],faces=new int[5];
        for(Direction direction:Direction.Plane.HORIZONTAL) {
            var middle=c.relative(direction,radius);
            int face=1<<direction.get2DDataValue();
            for(int u=1-radius;u<radius;u++) for(int y=0;y<4;y++) {
                var p=middle.relative(direction.getClockWise(),u).above(y);
                var kind=field(level,p);
                if(kind!=null) { counts[kind.seal()]++; faces[kind.seal()]|=face; }
            }
        }
        var guard=GOLEM;
        if(counts[2]>counts[guard.seal()]) guard=JAILER;
        if(counts[4]>counts[guard.seal()]) guard=BEAST;
        if(counts[guard.seal()]<12 || Integer.bitCount(faces[guard.seal()])<2
                || radius==6 && guard!=GOLEM) return null;
        int r=radius-1;
        var room=BoundingBox.fromCorners(c.offset(-r,0,-r),c.offset(r,3,r));
        // Look for a square with a continuous floor, not the mathematical
        // centre. The middle of the pink enclosure is a deep stairwell.
        var runs=new int[2*r+2];
        int best=-1,pad=0;
        BlockPos home=null;
        for(int z=-r;z<=r;z++) {
            int prev=0;
            for(int x=-r;x<=r;x++) {
                var at=c.offset(x,0,z);
                int i=x+r+1,above=runs[i];
                var floor=BuiltInRegistries.BLOCK.getKey(level.getBlockState(at.below()).getBlock());
                boolean solid=floor.getNamespace().equals("twilightforest") && floor.getPath().contains("castle")
                        && GarrisonSites.column(level,at,3,true);
                runs[i]=solid ? 1+min(min(prev,above),runs[i-1]) : 0;
                prev=above;
                if(runs[i]<3) continue;
                int margin=min(7,(runs[i]-1)/2);
                var q=at.offset(-margin,0,-margin);
                int score=margin*100-(int)q.distSqr(c);
                if(score>best && level.getBlockState(q).isAir()) { home=q; pad=margin; best=score; }
            }
        }
        if(home==null) return null;
        // Prefer a 7–9 wide floor, leaving the rare 11–15 wide chambers
        // available to the foundry guardian when its blueprint is disconnected.
        Cell cell=new Cell(guard,room,home,min(4,pad),pad>=5?25:pad*10);
        // Require a two-way passage away from the dormant occupant. Isolated
        // force-field fragments or filled-in cages are skipped.
        for(Direction d:Direction.Plane.HORIZONTAL) {
            var wall=c.relative(d,radius);
            for(int i=-r;i<=r;i++) {
                var p=wall.relative(d.getClockWise(),i);
                if(p.relative(d.getOpposite()).closerThan(home,3) || !doorColumn(level,p,guard)) continue;
                if(safe(level,p.relative(d)) && safe(level,p.relative(d.getOpposite()))) return cell;
            }
        }
        return null;
    }

    static Cell select(List<Cell> cells,List<GarrisonSite> reserved,GarrisonKind kind,boolean projection,int upper) {
        for(var cell:cells) {
            if(!projection && cell.guard()!=kind) continue;
            if(projection && (cell.room().minY()!=upper || cell.guard()==GOLEM)) continue;
            if(reserved.stream().noneMatch(s->s.room().intersects(cell.room()))) return cell;
        }
        return null;
    }

    private static boolean doorColumn(ServerLevel level,BlockPos feet,GarrisonKind kind) {
        return field(level,feet)==kind || field(level,feet.above())==kind;
    }
    private static boolean safe(ServerLevel level,BlockPos p) {
        return level.hasChunkAt(p) && GarrisonSites.column(level,p,2,false)
                && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir();
    }
    static Direction inward(BoundingBox room,BlockPos p) {
        if(p.getY()<room.minY() || p.getY()>room.maxY()) return null;
        if(p.getZ()>=room.minZ() && p.getZ()<=room.maxZ()) {
            if(p.getX()==room.minX()-1) return Direction.EAST;
            if(p.getX()==room.maxX()+1) return Direction.WEST;
        }
        if(p.getX()>=room.minX() && p.getX()<=room.maxX()) {
            if(p.getZ()==room.minZ()-1) return Direction.SOUTH;
            if(p.getZ()==room.maxZ()+1) return Direction.NORTH;
        }
        return null;
    }

    private static GarrisonData.Post matching(GarrisonData data,BlockPos pos,GarrisonKind color) {
        for(var post:data.posts.values()) {
            var s=post.site;
            if(s.seal()!=0 && (s.seal()==color.seal() || s.projected()) && inward(s.room(),pos)!=null) return post;
        }
        return null;
    }
    static boolean wake(GarrisonMob mob) {
        if(!(mob.level() instanceof ServerLevel level) || mob.castle()==null || mob.suspended() || !mob.sealed()) return false;
        var data=GarrisonData.get(level);
        var post=data.posts.get(mob.site());
        if(post==null || post.waiting || post.site.seal()==0 || post.slot(mob.getUUID())<0) return false;
        for(var p:level.players()) if(post.site.contains(p.blockPosition()) && p.onGround() && !p.onClimbable()
                && GarrisonSpawns.allowed(p) && mob.hasLineOfSight(p)) {
            post.awakened=true;
            data.setDirty();
            return true;
        }
        return false;
    }

    private static Component name(GarrisonSite site) {
        return Component.translatable(site.kinds().get(0).type().getDescriptionId());
    }
    static void hint(ServerPlayer player,GarrisonData data) {
        if(!(player.pick(5,0,false) instanceof BlockHitResult b) || b.getType()!=HitResult.Type.BLOCK) return;
        var color=field(player.serverLevel(),b.getBlockPos());
        if(color==null || TowerEvents.castleClosed(player.serverLevel(),b.getBlockPos())) return;
        var post=matching(data,b.getBlockPos(),color);
        if(post==null || post.waiting) return;
        var site=post.site;
        boolean inside=site.contains(player.blockPosition());
        String action=inside?"离开":post.cleared>=0?"进入":post.awakened?"再战":"入内唤醒";
        player.displayClientMessage(Component.literal(site.projected()?"§d投影封印 · ":"§e")
                .append(name(site)).append(" §f空手或持剑右击力场"+action),true);
    }

    // Never move anyone to an arbitrary history position. A passage moves
    // across just this wall, with a validated landing on both sides.
    static BlockPos crossing(ServerLevel level,GarrisonSite site,BlockPos clicked,ServerPlayer p,GarrisonMob mob) {
        var row=site.room();
        var dir=inward(row,clicked);
        if(dir==null) return null;
        var color=field(level,clicked);
        boolean exit=site.contains(p.blockPosition());
        var plane=clicked.atY(row.minY());
        var from=p.blockPosition();
        int side=(from.getX()-plane.getX())*dir.getStepX()+(from.getZ()-plane.getZ())*dir.getStepZ();
        if(color==null || !site.projected() && color.seal()!=site.seal() || (exit?side<1:side>0)) return null;
        for(int i:new int[]{0,1,-1,2,-2,3,-3}) {
            var q=plane.relative(dir.getClockWise(),i);
            if(inward(row,q)!=dir || !level.hasChunkAt(q) || !doorColumn(level,q,color)) continue;
            BlockPos a=q.relative(dir),b=q.relative(dir.getOpposite());
            if(!safe(level,a) || !safe(level,b)) continue;
            var dest=exit?b:a;
            var end=Vec3.atBottomCenterOf(dest);
            if(!exit && mob!=null && mob.isAlive() && mob.distanceToSqr(end)<9) continue;
            var box=p.getBoundingBox().move(end.subtract(p.position()));
            if(!level.noCollision(p,box) || !level.getEntities(p,box,e->e.isAlive() && e.isPickable()).isEmpty()) continue;
            return dest;
        }
        return null;
    }

    private static final Map<ServerPlayer,Long> LAST=new WeakHashMap<>();
    @SubscribeEvent public static void touch(PlayerInteractEvent.RightClickBlock event) {
        if(event.getHand()!=InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer p)
                || !GarrisonSpawns.twilight(p.serverLevel()) || p.isSpectator() || !p.isAlive() || TowerEvents.inFight(p)
                || !event.getItemStack().isEmpty() && !event.getItemStack().is(ItemTags.SWORDS)) return;
        var level=p.serverLevel();
        var pos=event.getPos();
        if(!pos.closerToCenterThan(p.getEyePosition(),6) || !level.hasChunkAt(pos)) return;
        GarrisonKind color=field(level,pos);
        if(color==null || TowerEvents.castleClosed(level,pos)) return;
        var data=GarrisonData.get(level);
        var post=matching(data,pos,color);
        if(post==null && GarrisonSpawns.allowed(p) && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            var start=level.structureManager().getStructureWithPieceAt(pos,GarrisonSpawns.CASTLE);
            if(!start.isValid()) return;
            for(var site:new GarrisonSites(level,start,pos).survey()) {
                if(site.seal()!=color.seal() && !site.projected()) continue;
                if(inward(site.room(),pos)!=null) {
                    GarrisonSpawns.spawn(level,site);
                    post=matching(data,pos,color);
                    break;
                }
                if(site.seal()==color.seal()) p.displayClientMessage(name(site).copy().append(
                        " §f所在力场  "+site.center().toShortString()),true);
            }
        }
        if(post==null) return;
        boolean exit=post.site.contains(p.blockPosition());
        if(!exit && (post.waiting || !GarrisonSpawns.allowed(p))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        if(p.isPassenger() || p.isSleeping() || level.getGameTime()-LAST.getOrDefault(p,-10L)<8) return;
        var mob=data.loaded.get(post.occupants[0]);
        if(!exit && post.cleared<0 && (mob==null || mob.suspended())) return;
        var dest=crossing(level,post.site,pos,p,mob);
        if(dest==null) {
            p.displayClientMessage(Component.literal("§e墙后没有安全落脚点，沿力场换个位置再试。"),true);
            return;
        }
        LAST.put(p,level.getGameTime());
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
        p.teleportTo(dest.getX()+.5,dest.getY(),dest.getZ()+.5);
        if(!exit && mob!=null && mob.sealed()) {
            post.awakened=true;
            data.setDirty();
            mob.sealed(false);
        }
        level.playSound(null,dest,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.8f,exit?.74f:1.38f);
        p.displayClientMessage(exit?Component.literal("§b已离开力场"):
                name(post.site).copy().append(" §f· 空手或持剑右击力场可撤离"),true);
    }
}
