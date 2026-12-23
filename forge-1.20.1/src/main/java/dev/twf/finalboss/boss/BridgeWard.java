package dev.twf.finalboss.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One counter per cast. Each pair keeps the patch of masonry lit at its own lock. */
final class BridgeWard {
    private static final int BLUE=0x479dff, WHITE=0xbef4ff;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int REACH=20;
    private final AerialCast cast;
    private final ApocalypseKnight boss;
    private final Rune[] lit=new Rune[3];
    private Rune captured;
    private Vec3 impact, relay, landing;
    private int caughtAt;
    private ServerPlayer pilot;

    BridgeWard(AerialCast cast) {
        this.cast=cast;
        boss=cast.boss;
    }
    boolean charged() { return captured!=null; }

    private record Rune(BoundingBox piece, boolean bridge, BlockPos block, Direction side) {
        boolean alongX() { return piece.getXSpan()>=piece.getZSpan(); }
        Vec3 face() { return Vec3.atCenterOf(block).relative(side,.56); }

        // Both parapets, the road between them and the supports below belong
        // to the same short span. A nearby tower is a different surface.
        boolean accepts(BlockPos p) {
            if(!bridge) return piece.isInside(p) && abs(p.getX()-block.getX())<=3
                    && abs(p.getZ()-block.getZ())<=3 && abs(p.getY()-block.getY())<=3;
            int delta=alongX()?p.getX()-block.getX():p.getZ()-block.getZ();
            return abs(delta)<=4 && insideBridge(piece,p) && abs(p.getY()-block.getY())<=7;
        }
    }

    private static boolean insideBridge(BoundingBox piece,BlockPos p) {
        // Twilight's arches descend below the registered deck box by up to one third of its length.
        return p.getX()>=piece.minX() && p.getX()<=piece.maxX() && p.getZ()>=piece.minZ()
                && p.getZ()<=piece.maxZ() && p.getY()<=piece.maxY()
                && p.getY()>=piece.minY()-max(piece.getXSpan(),piece.getZSpan())/3;
    }

    private boolean masonry(BlockPos p) {
        var id=BuiltInRegistries.BLOCK.getKey(boss.world().getBlockState(p).getBlock());
        return id.getNamespace().equals("twilightforest") && id.getPath().contains("castle");
    }

    boolean light(int wave,ServerPlayer target) {
        if(charged() || !boss.arena.natural) return false;
        var map=boss.arena.landmarks;
        Vec3 eye=target.getEyePosition();
        Rune best=null;
        double distance=REACH*REACH;
        for(boolean bridge:new boolean[]{true,false}) {
            for(var piece:bridge?map.bridges():map.towers()) {
                boolean east=piece.getXSpan()>=piece.getZSpan();
                int depth=bridge?max(piece.getXSpan(),piece.getZSpan())/3:0;
                double x=Mth.clamp(eye.x,piece.minX()+.5,piece.maxX()+.5);
                double y=Mth.clamp(eye.y,piece.minY()-depth+.5,piece.maxY()+.5);
                double z=Mth.clamp(eye.z,piece.minZ()+.5,piece.maxZ()+.5);
                if(eye.distanceToSqr(x,y,z)>distance) continue;
                // Raycast to real stone, including the nearest arch or tower face.
                // A broken section, an intervening wall or an unloaded chunk cannot light.
                for(int i=0;i<4;i++) {
                    Vec3 goal;
                    if(bridge) {
                        double edgeX=eye.x<piece.getCenter().getX()?piece.minX()+.5:piece.maxX()+.5;
                        double edgeZ=eye.z<piece.getCenter().getZ()?piece.minZ()+.5:piece.maxZ()+.5;
                        goal=switch(i) {
                            case 0 -> new Vec3(x,piece.minY()+1.5,z);
                            case 1 -> new Vec3(east?x:edgeX,y,east?edgeZ:z);
                            case 2 -> new Vec3(east?x:edgeX,piece.minY()+.5,east?edgeZ:z);
                            default -> new Vec3(x,piece.minY()+.5,z);
                        };
                    } else {
                        goal=switch(i) {
                            case 0 -> new Vec3(piece.minX()+.5,y,z);
                            case 1 -> new Vec3(piece.maxX()+.5,y,z);
                            case 2 -> new Vec3(x,y,piece.minZ()+.5);
                            default -> new Vec3(x,y,piece.maxZ()+.5);
                        };
                    }
                    var hit=HunterSalvo.collision(boss,eye,goal);
                    if(hit==null || hit.isInside()) continue;
                    var p=hit.getBlockPos();
                    if(!(bridge?insideBridge(piece,p):piece.isInside(p)) || !masonry(p)) continue;
                    double d=eye.distanceToSqr(hit.getLocation());
                    if(d>=distance) continue;
                    best=new Rune(piece,bridge,p,hit.getDirection());
                    distance=d;
                }
            }
            if(best!=null) break; // The bridge wins over the tower attached to it.
        }
        lit[wave]=best;
        if(best!=null) boss.fx().cue(Fx.Cue.LINK,eye,best.face(),BLUE,10);
        return best!=null;
    }

    void catchBolt(int wave,BlockHitResult hit,ServerPlayer target) {
        // A missed red missile lives beyond the cast. It may still go cold on
        // stone but must never interrupt another attack or award a second break.
        if(charged() || boss.cast!=cast || cast.t>=AerialCast.duration(cast.id)) return;
        Rune rune=lit[wave];
        if(rune==null || !rune.accepts(hit.getBlockPos()) || !masonry(hit.getBlockPos())) return;
        captured=rune;
        impact=hit.getLocation();
        relay=relayEnd(rune);
        pilot=target;
        caughtAt=cast.t;
        boss.fx().burst(impact,WHITE);
        boss.sound(impact,SoundEvents.BELL_BLOCK,1.46f);
        boss.hint("§b钟纹已亮  §f躲完三轮，骑士将破甲");
    }

    // Route the pulse along the visible outside of one parapet, then arc to
    // the rider. Never drag it back and forth when the rider changes sides.
    private Vec3 relayEnd(Rune rune) {
        if(!rune.bridge) return rune.face();
        var box=rune.piece;
        boolean x=rune.alongX();
        int low=x?box.minX():box.minZ(), high=x?box.maxX():box.maxZ();
        double from=x?impact.x:impact.z;
        double to=x?boss.getX():boss.getZ();
        if(to>=from && high-from<3 || to<from && from-low<3) to=to>=from?low:high;
        double lane=Mth.clamp(from+copySign(10,to-from),low+.5,high+.5);
        double edgeX=impact.x<box.getCenter().getX()+.5?box.minX()-.12:box.maxX()+1.12;
        double edgeZ=impact.z<box.getCenter().getZ()+.5?box.minZ()-.12:box.maxZ()+1.12;
        return new Vec3(x?lane:edgeX,box.minY()+2.85,x?edgeZ:lane);
    }

    private void glyph(Rune rune,boolean charged,int time) {
        var fx=boss.fx();
        var n=Vec3.atLowerCornerOf(rune.side.getNormal());
        Vec3 up=rune.side.getAxis().isVertical()?new Vec3(0,0,-1):UP;
        Vec3 right=up.cross(n), c=rune.face();
        // A flared bell outline, its clapper, and a row of receding runes.
        int tint=charged?WHITE:BLUE;
        for(int side:new int[]{-1,1}) {
            Vec3 top=c.add(up.scale(1.15)), shoulder=c.add(up.scale(.76)).add(right.scale(side*.72));
            Vec3 skirt=c.add(up.scale(-.34)).add(right.scale(side*.84));
            Vec3 lip=c.add(up.scale(-.78)).add(right.scale(side*1.23));
            fx.line(top,shoulder,tint,.14);
            fx.line(shoulder,skirt,tint,.14);
            fx.line(skirt,lip,tint,.14);
            fx.line(lip,c.add(up.scale(-.78)),WHITE,.11);
            Vec3 axis=rune.bridge?(rune.alongX()?new Vec3(1,0,0):new Vec3(0,0,1)):right;
            for(int j=2;j<=4;j++) {
                Vec3 point=c.add(axis.scale(side*j));
                if(!rune.bridge || insideBridge(rune.piece,BlockPos.containing(point.subtract(n.scale(.1)))))
                    fx.dot(point,(time/3+j)%3==0?.22:.11,tint);
            }
        }
        double swing=sin(time*.32)*.42;
        fx.dot(c.add(right.scale(swing)).subtract(up.scale(1.09)),.25,WHITE);
    }

    void draw(int t,int activeWaves) {
        if(!charged()) {
            for(int i=0;i<lit.length;i++) if(lit[i]!=null) {
                if((activeWaves&(1<<i))==0) { lit[i]=null; continue; }
                boolean duplicate=false;
                for(int j=0;j<i;j++) if(lit[i].equals(lit[j])) duplicate=true;
                if(!duplicate) glyph(lit[i],false,t);
            }
            return;
        }
        glyph(captured,true,t);
        var fx=boss.fx();
        int age=t-caughtAt;
        if(captured.bridge) {
            Vec3 corner=captured.alongX()?new Vec3(impact.x,relay.y,relay.z):new Vec3(relay.x,relay.y,impact.z);
            Vec3 top=impact.lerp(corner,min(1,age/5.));
            fx.line(impact,top,BLUE,.12);
            double fraction=Mth.clamp((age-5)/13.,0,1);
            int count=max(1,(int)ceil(corner.distanceTo(relay)));
            for(int i=0;i<count*fraction;i++) {
                Vec3 a=corner.lerp(relay,(i+.05)/count), b=corner.lerp(relay,(i+.95)/count);
                fx.line(a,b,(age-i)%11<3?WHITE:BLUE,.18);
            }
            fx.dot(age<5?top:corner.lerp(relay,fraction),.46,WHITE);
        }
        int remaining=AerialCast.duration(cast.id)-t;
        if(remaining<=18) {
            Vec3 chest=boss.position().add(0,1.8,0);
            double progress=1-remaining/18.;
            Vec3 p=relay.lerp(chest,progress);
            fx.line(relay,p,BLUE,.14);
            fx.dot(p,.55,WHITE);
        }
    }

    /** Walkable deck first, then a clear hover off the tower. Never choose a
     * blocked destination or chase a departed pilot back across the castle. */
    private Vec3 landingPoint() {
        if(!boss.targets().contains(pilot) || pilot.distanceToSqr(impact)>25*25 ||
                boss.position().distanceToSqr(impact)>56*56) return null;
        if(captured.bridge) {
            var box=captured.piece;
            boolean x=captured.alongX();
            int low=x?box.minX():box.minZ(), high=x?box.maxX():box.maxZ();
            int at=Mth.clamp(x?pilot.getBlockX():pilot.getBlockZ(),low,high);
            for(int offset:new int[]{-2,2,0,-4,4,-6,6}) {
                int lane=at+offset;
                if(lane<low+1 || lane>high-1) continue;
                BlockPos foot=new BlockPos(x?lane:box.getCenter().getX(),box.minY()+2,
                        x?box.getCenter().getZ():lane);
                Vec3 goal=Vec3.atBottomCenterOf(foot);
                if(clear(goal) && masonry(foot.below()) &&
                        boss.world().getBlockState(foot.below()).isFaceSturdy(boss.world(),foot.below(),Direction.UP))
                    return goal;
            }
        }
        Vec3 goal=captured.face().relative(captured.side,2.35);
        if(captured.side==Direction.DOWN) goal=goal.add(0,-2,0);
        return clear(goal)?goal:null;
    }

    private boolean clear(Vec3 goal) {
        if(!boss.arena.flight.contains(goal) || !KnightNavigation.clear(boss,goal,goal,false)) return false;
        AABB body=boss.getBoundingBox().move(goal.subtract(boss.position()));
        for(var p:boss.targets()) if(body.intersects(p.getBoundingBox())) return false;
        return !boss.level().containsAnyLiquid(body);
    }

    boolean descend(int tick) {
        if(!charged()) return false;
        var fx=boss.fx();
        if(tick==0) {
            landing=landingPoint();
            Vec3 chest=boss.position().add(0,1.8,0);
            fx.cue(Fx.Cue.LINK,relay,chest,WHITE,12);
            fx.burst(chest,BLUE);
            boss.sound(chest,SoundEvents.GLASS_BREAK,.74f);
        }
        if(landing==null || tick>=30) return false;
        if(!clear(landing)) { landing=null; return false; }
        fx.ring(landing.add(0,.08,0),1.65,BLUE);
        // Bank over the parapet before putting the hooves down. The normal
        // mounted navigator sweeps every segment and can still steer around a roof.
        Vec3 goal=landing;
        if(captured.bridge && landing.y==captured.piece.minY()+2 &&
                landing.subtract(boss.position()).horizontalDistanceSqr()>4) {
            Vec3 approach=landing.add(0,4,0);
            if(clear(approach)) goal=approach;
        }
        boss.pose(goal,impact,true,3.25);
        if(boss.position().distanceToSqr(landing)<.001) {
            boss.sound(landing,SoundEvents.ANVIL_LAND,.88f);
            fx.crash(landing.add(0,2,0),landing,WHITE,16);
            cast.hover();
        }
        return true;
    }
}
