package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static java.lang.Math.*;

/** Private, harmless echoes. Only structure coordinates survive a survey, never chunk references.
 *  Vanilla doors and the lamp keep their normal behaviour. A swing in the air is sufficient
 *  to touch a projection, so there is no target mob, block replacement or client hit packet. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID)
final class CastleVisit {
    private static final ResourceLocation TWILIGHT=id("twilight_forest");
    private static final ResourceKey<Structure> CASTLE=ResourceKey.create(Registries.STRUCTURE,id("final_castle"));
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("twilightforest",path); }
    private static final Map<ServerPlayer,CastleVisit> GUESTS=new WeakHashMap<>();
    private static final int ICE=0x65dfff, GOLD=0xffbf48, PINK=0xff80d0;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final String[] NAMES={"终钟骑枪","归蹄大剑","镜返刃盾","缚雷重弩","双蚀权杖","四骑魂钟"};
    private Vec3 bell,forge,roof,bridge,bridgeEnd,altar,wall,along,thorns,clasp,door,doorSide,blueSpan;
    private double headroom;
    private BoundingBox room,foundry;
    private String kind="";
    private int nextSurvey, nextHint, bellStart=-1000, nextShadow, nextMirror, ashStart=-1000, doorAt=-1000,
            struck=-1000, chosen, until, lampWait;
    private boolean insideBell,insideForge;
    private final List<BoundingBox> ruins=new ArrayList<>();

    private static boolean visitor(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && TWILIGHT.equals(p.level().dimension().location())
                && !TowerEvents.inFight(p);
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        var v=GUESTS.get(p);
        if(v!=null && v.altar!=null && p.tickCount<v.until && p.isAlive() && !p.isSpectator()
                && p.level().dimension().location().equals(TWILIGHT) && !TowerEvents.inFight(p)) {
            if(p.tickCount%3==0) drawMoulds(Fx.of(p),v.altar,-1);
            return;
        }
        if(!visitor(p)) { if(v!=null) GUESTS.remove(p); return; }
        if(v==null && (p.tickCount+p.getId())%12!=0) return;
        if(v==null || p.tickCount>=v.nextSurvey) {
            if(TowerEvents.castleClosed(p.serverLevel(),p.blockPosition())) { GUESTS.remove(p); return; }
            var start=castle(p,p.blockPosition());
            if(!start.isValid()) { GUESTS.remove(p); return; }
            if(v==null || v.altar!=null) { v=new CastleVisit(); GUESTS.put(p,v); }
            v.survey(p,start);
        }
        v.step(p);
    }
    private static StructureStart castle(ServerPlayer p,BlockPos pos) {
        return p.serverLevel().structureManager().getStructureWithPieceAt(pos,CASTLE);
    }
    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent e) {
        if(e.getEntity() instanceof ServerPlayer p) GUESTS.remove(p);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { GUESTS.clear(); }

    static Vec3 floor(BoundingBox box,int y) {
        return Vec3.atBottomCenterOf(box.getCenter().atY(box.minY()+y)).add(0,.04,0);
    }
    private void survey(ServerPlayer p,StructureStart start) {
        nextSurvey=p.tickCount+8;
        room=foundry=null; kind=""; bell=forge=roof=blueSpan=null;
        ruins.clear();
        List<BoundingBox> dungeon=new ArrayList<>(),bridges=new ArrayList<>();
        BoundingBox upperExit=null;
        for(var piece:start.getPieces()) {
            var key=BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
            if(key==null || !key.getNamespace().equals("twilightforest")) continue;
            String type=key.getPath();
            var box=piece.getBoundingBox();
            // The outside bell tower has its bridge landing eight blocks above its base.
            // The 11-wide relay on the main roof is a different component.
            switch(type) {
                case "tffcbelto" -> {
                    var low=floor(box,9);
                    if(bell==null || p.position().distanceToSqr(low)<p.position().distanceToSqr(bell)) bell=low;
                }
                case "tffcdunbor" -> {
                    var low=floor(box,0);
                    if(forge==null || p.position().distanceToSqr(low)<p.position().distanceToSqr(forge)) {
                        foundry=box;
                        forge=low;
                    }
                }
                case "tffcbri" -> bridges.add(box);
                case "tffcdunex" -> { if(upperExit==null || box.minY()>upperExit.minY()) upperExit=box; }
                case "tffcbogaz" -> roof=floor(box,0);
                case "tffcdamt","tffcwrt","tffcfth21" -> ruins.add(box);
            }
            if(type.startsWith("tffcdun")) dungeon.add(box);
            if(!box.isInside(p.blockPosition())) continue;
            if(type.startsWith("tffcdun") || type.equals("tffcbri") || type.equals("tffcsito")
                    || type.equals("tffcdamt") || type.equals("tffcwrt")) {
                room=box; kind=type;
            }
        }
        insideBell=near(bell,p.position(),14,7);
        // 4.3.2508 can put the lower staircase hundreds of blocks from its exit.
        // Those disconnected blueprint rooms are not necessarily carved in the world.
        // Keep the actual foundry usable and mirror it at the last accessible pink door.
        if(upperExit!=null && kind.startsWith("tffcdun") && !kind.equals("tffcdunbor")
                && room.minY()>=upperExit.minY() && nextRoom(upperExit,foundry,dungeon)==null) {
            foundry=upperExit;
            forge=floor(foundry,0);
        }
        insideForge=foundry!=null && foundry.isInside(p.blockPosition());
        if(insideBell) for(var span:bridges) {
            var c=floor(span,2);
            if(blueSpan==null || c.distanceToSqr(bell)<blueSpan.distanceToSqr(bell)) blueSpan=c;
        }
        if(room!=null && p.tickCount>=nextShadow && (kind.equals("tffcbri") || kind.equals("tffcsito")
                || kind.equals("tffcdamt") || kind.equals("tffcwrt"))) shadow(p);
        if(kind.startsWith("tffcdun") && (!insideForge || kind.equals("tffcdunex"))) dungeon(p,dungeon);
        if(insideBell || insideForge) return;
        if(p.tickCount>=nextHint && !ruins.isEmpty() && p.pick(5,0,false) instanceof BlockHitResult hit
                && thorn(hit.getBlockPos(),p))
            hint(p,"§6荆棘深处有铜光。用余烬之灯点燃根须。",110);
    }
    private static boolean near(Vec3 a,Vec3 b,double radius,double dy) {
        return a!=null && abs(a.y-b.y)<dy && a.subtract(b).horizontalDistanceSqr()<radius*radius;
    }
    private void hint(ServerPlayer p,String text,int delay) {
        nextHint=p.tickCount+delay;
        p.displayClientMessage(Component.literal(text),true);
    }
    private static void sound(ServerPlayer p,Vec3 at,SoundEvent sound,float pitch) {
        if(p.connection!=null) p.connection.send(new ClientboundSoundPacket(
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),SoundSource.BLOCKS,
                at.x,at.y,at.z,1.2f,pitch,p.getRandom().nextLong()));
    }
    private static Vec3 flat(Vec3 v) {
        v=v.multiply(1,0,1);
        return v.lengthSqr()<.0001?new Vec3(1,0,0):v.normalize();
    }
    private void shadow(ServerPlayer p) {
        Vec3 heading=flat(p.getLookAngle());
        boolean span=kind.equals("tffcbri");
        if(span) {
            var axis=room.getXSpan()>room.getZSpan()?new Vec3(1,0,0):new Vec3(0,0,1);
            heading=axis.dot(heading)<0?axis.reverse():axis;
        }
        Vec3 side=heading.cross(UP);
        bridge=p.position().add(side.scale(span?5:9)).subtract(heading.scale(span?18:12)).add(0,1,0);
        bridgeEnd=bridge.add(heading.scale(34));
        Fx fx=Fx.of(p);
        fx.cue(Fx.Cue.HORSE,bridge,bridgeEnd,ICE,52);
        sound(p,p.position().subtract(heading.scale(7)),SoundEvents.HORSE_GALLOP,.63f);
        nextShadow=p.tickCount+176;
        if(span) {
            Vec3 end=floor(room,0).add(heading.scale((max(room.getXSpan(),room.getZSpan())-1)*.5));
            end=new Vec3(end.x,p.getY()+.14,end.z);
            fx.cue(Fx.Cue.SHOCK,end,end.add(0,0,2.6),ICE,34);
        }
    }
    // Work back from the forge through adjoining chambers. Point into the next room,
    // rather than drawing the player through the walls of a parallel gallery.
    static BoundingBox nextRoom(BoundingBox room,BoundingBox goal,List<BoundingBox> rooms) {
        if(goal==null || room==goal) return null;
        Set<BoundingBox> seen=new HashSet<>();
        Deque<BoundingBox> wave=new ArrayDeque<>();
        wave.add(goal);
        seen.add(goal);
        while(!wave.isEmpty()) {
            BoundingBox near=wave.removeFirst();
            var edge=near.inflatedBy(2);
            for(var candidate:rooms) {
                if(!edge.intersects(candidate) || !seen.add(candidate)) continue;
                if(candidate==room) return near;
                wave.addLast(candidate);
            }
        }
        return null;
    }
    private void dungeon(ServerPlayer p,List<BoundingBox> rooms) {
        Fx fx=Fx.of(p);
        var feet=p.position();
        var hit=p.pick(5,0,false);
        if(hit instanceof BlockHitResult b && hit.getType()==HitResult.Type.BLOCK && p.tickCount>=nextMirror) {
            var key=BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(b.getBlockPos()).getBlock());
            if(key.getNamespace().equals("twilightforest") && key.getPath().endsWith("_force_field")) {
                var side=Vec3.atLowerCornerOf(b.getDirection().getNormal()).cross(UP);
                Vec3 foot=b.getLocation().subtract(p.getLookAngle().scale(.35));
                foot=new Vec3(foot.x,feet.y,foot.z);
                fx.cue(Fx.Cue.STAMP,foot,foot.add(side),ICE,31);
                sound(p,feet.subtract(flat(p.getLookAngle()).scale(2)),SoundEvents.HORSE_BREATHE,.84f);
                nextMirror=p.tickCount+100;
            }
        }
        var next=nextRoom(room,foundry,rooms);
        if(next!=null) {
            Vec3 aim=flat(Vec3.atCenterOf(next.getCenter()).subtract(feet));
            Vec3 tile=feet.add(0,.09,0).add(aim.scale(1.6+p.tickCount/8%4));
            fx.cue(Fx.Cue.LINK,tile,tile.add(aim.scale(.9)),PINK,14);
        }
    }
    private static boolean thorn(BlockPos pos,ServerPlayer p) {
        var key=BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(pos).getBlock());
        return key.equals(id("green_thorns")) || key.equals(id("brown_thorns"));
    }
    @SubscribeEvent public static void touch(PlayerInteractEvent.RightClickBlock e) {
        if(!(e.getEntity() instanceof ServerPlayer p) || !visitor(p)) return;
        var pos=e.getPos();
        var key=BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(pos).getBlock());
        if(!key.getNamespace().equals("twilightforest") || TowerEvents.castleClosed(p.serverLevel(),pos)) return;
        if(key.getPath().equals("yellow_castle_door") && e.getHand()==InteractionHand.MAIN_HAND
                && castle(p,pos).isValid()) {
            Vec3 dir=Vec3.atLowerCornerOf(p.getDirection().getNormal());
            Vec3 origin=Vec3.atCenterOf(pos).add(dir.scale(1.6));
            origin=new Vec3(origin.x,p.getY()+.1,origin.z);
            Vec3 cross=dir.cross(UP);
            var v=GUESTS.computeIfAbsent(p,unused->new CastleVisit());
            v.door=origin;
            v.doorSide=cross;
            v.doorAt=p.tickCount;
            Fx fx=Fx.of(p);
            for(int s:new int[]{-1,1}) {
                var edge=origin.add(cross.scale(1.4*s));
                var tip=origin.add(cross.scale(5*s));
                fx.cue(Fx.Cue.LINK,origin,edge,GOLD,14);
                for(int i=0;i<5;i++) {
                    Vec3 seed=edge.lerp(tip,i/4.);
                    fx.cue(Fx.Cue.PIN,seed.add(0,3+i*.1,0),seed,GOLD,32+i*3);
                }
            }
        }
        if(!thorn(pos,p) || !BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem()).equals(id("lamp_of_cinders"))) return;
        var v=GUESTS.get(p);
        if(v==null) {
            var start=castle(p,pos);
            if(!start.isValid()) return;
            v=new CastleVisit();
            GUESTS.put(p,v);
            v.survey(p,start);
        }
        if(v.ruins.stream().noneMatch(b->b.inflatedBy(6).isInside(pos))) return;
        v.thorns=Vec3.atCenterOf(pos);
        v.clasp=v.thorns.add(0,1.5,0).add(flat(p.getLookAngle()).cross(UP).scale(1.4));
        v.lampWait=p.tickCount+30;
    }
    private void step(ServerPlayer p) {
        int now=p.tickCount;
        boolean draw=now%3==0;
        if(draw && door!=null && now-doorAt<70) {
            var fx=Fx.of(p);
            double gap=min(1.6,.12*(now-doorAt));
            for(int s:new int[]{-1,1}) {
                Vec3 a=door.add(doorSide.scale(s*gap)), b=door.add(doorSide.scale(5*s));
                fx.shape(Fx.Kind.SPEARS,a,b,GOLD,1);
                fx.line(a,a.add(0,2.65,0),ICE,.064);
            }
        }
        if(draw && bridge!=null && nextShadow-now>124) {
            var fx=Fx.of(p);
            Vec3 saddle=bridge.lerp(bridgeEnd,1-(nextShadow-now-124)/52.).add(0,1.82,0);
            Vec3 forward=flat(bridgeEnd.subtract(bridge));
            Vec3 helmet=saddle.add(0,1.05,0).add(forward.scale(.31));
            fx.line(saddle,helmet,0x291940,.68);
            fx.dot(helmet,.38,0x453f7c);
            fx.line(helmet.add(forward.scale(.22)),helmet.add(forward.scale(.49)),ICE,.085);
            Vec3 hand=saddle.add(0,.54,0).add(forward.scale(.48));
            fx.line(hand.add(forward.scale(-1)),hand.add(forward.scale(3.2)).add(0,.34,0),GOLD,.094);
        }
        if(draw && thorns!=null) {
            if(lampWait>0) {
                if(BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(BlockPos.containing(thorns)).getBlock())
                        .equals(id("burnt_thorns"))) {
                    ashStart=now; lampWait=0;
                    Fx.of(p).cue(Fx.Cue.LINK,thorns,clasp,GOLD,12);
                } else if(lampWait<now) { lampWait=0; thorns=null; }
            } else if(now-ashStart>75) thorns=null;
            else if(now-ashStart<=10) {
                var tip=thorns.lerp(clasp,(now-ashStart)/10.);
                Fx.of(p).line(thorns,tip,0xff8335,.17);
                Fx.of(p).dot(tip,.42,GOLD);
            }
            else {
                Fx fx=Fx.of(p);
                var tangent=flat(p.position().subtract(clasp)).cross(UP);
                Vec3 a=clasp.add(0,.45,0),b=clasp.add(0,-.45,0);
                for(int s:new int[]{-1,1}) {
                    var edge=clasp.add(tangent.scale(.4*s));
                    fx.line(a,edge,0x75ffa8,.11);
                    fx.line(edge,b,0x75ffa8,.11);
                }
                fx.line(clasp.subtract(tangent.scale(.54)),clasp.add(tangent.scale(.54)),GOLD);
                if(now-ashStart==12) hint(p,"§a马衔扣  §f·  挥击绿光，扯断缰绳",52);
                if(p.swinging && p.getEyePosition().distanceTo(clasp)<4.5
                        && p.getLookAngle().dot(clasp.subtract(p.getEyePosition()).normalize())>.978) {
                    fx.burst(clasp,ICE);
                    sound(p,clasp,SoundEvents.CHAIN_BREAK,.77f);
                    thorns=null;
                }
            }
        }
        if(!insideBell && !insideForge) return;
        Vec3 center=insideBell?bell:forge;
        boolean swing=p.swinging && p.swingTime==1 && p.swingingArm==InteractionHand.MAIN_HAND;
        if(!draw && !swing && now-bellStart>72 && now-struck>80) return;
        int aim=target(p.getEyePosition(),p.getLookAngle(),center,insideBell);
        if(aim>=0 && swing && (insideBell?now-bellStart>72:now-struck>80)) {
            Vec3 contact=insideBell?center.add(0,1.5,0):mould(center,aim);
            var ray=new ClipContext(p.getEyePosition(),contact,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p);
            if(p.level().clip(ray).getType()==HitResult.Type.MISS) {
                if(insideBell) {
                    bellStart=now;
                    hint(p,"§b钟腹空空。蓝纹向外散开……",35);
                    sound(p,center,SoundEvents.CHAIN_STEP,.53f);
                } else {
                    struck=now; chosen=aim;
                    along=flat(contact.subtract(center));
                    headroom=foundry.getYSpan()-2.5;
                    double span=min(foundry.getXSpan(),foundry.getZSpan())*.5-1.5;
                    double reach=(span-4*min(abs(along.x),abs(along.z)))/max(abs(along.x),abs(along.z));
                    wall=center.add(along.scale(reach)).add(0,2,0);
                    hint(p,"§6"+NAMES[aim]+"  §f·  看模具后方的残影",85);
                    sound(p,contact,SoundEvents.ANVIL_USE,1.28f);
                }
            }
        }
        if(draw && now>=nextHint) {
            if(insideBell) hint(p,"§b空钟  §f·  靠近钟下，瞄准蓝绳挥手拉动",64);
            else hint(p,aim<0?"§6锻炉  §f·  靠近六副模具，瞄准其中一副挥击":"§6"+NAMES[aim]+"  §f·  挥击模具看招",aim<0?36:18);
        }
        Fx fx=Fx.of(p);
        if(insideBell) ring(p,fx,now-bellStart,draw);
        else {
            if(draw) drawMoulds(fx,forge,aim);
            if(now-struck<80) preview(p,fx,now-struck,draw);
        }
    }

    static Vec3 mould(Vec3 center,int i) {
        double a=i*PI/3;
        return center.add(3.25*cos(a),1.32,3.25*sin(a));
    }
    static int target(Vec3 eye,Vec3 look,Vec3 center,boolean rope) {
        Vec3 end=eye.add(look.scale(4.5));
        double nearest=Double.POSITIVE_INFINITY;
        int hit=-1;
        for(int i=0;i<(rope?1:6);i++) {
            var mark=rope?center.add(0,1.5,0):mould(center,i);
            var box=new AABB(mark,mark).inflate(.51,rope?1.02:.55,.51);
            var contact=box.clip(eye,end);
            if(contact.isEmpty()) continue;
            double distance=eye.distanceToSqr(contact.get());
            if(distance<nearest) { nearest=distance; hit=i; }
        }
        return hit;
    }
    /** A visual echo only. The actual relics are already in the victory chest. */
    static void moulds(ServerPlayer player,Vec3 center) {
        var v=new CastleVisit();
        v.altar=center;
        v.until=player.tickCount+160;
        GUESTS.put(player,v);
        drawMoulds(Fx.of(player),center,-1);
    }
    private static void drawMoulds(Fx fx,Vec3 center,int focus) {
        for(int i=0;i<6;i++) {
            var mark=mould(center,i);
            fx.shape(Fx.Kind.RELIC_MOULD,mark,null,i,i==focus?1.18:1);
            fx.ring(mark.add(0,-1.25,0),.69,i==focus?ICE:GOLD);
        }
    }
    static double swing(int t) {
        return t>=0 && t<48 ? sin(t*PI/12)*28*(1-t/52.):0;
    }
    private void ring(ServerPlayer p,Fx fx,int t,boolean draw) {
        if(draw) {
            fx.shape(Fx.Kind.HOLLOW_BELL,bell.add(0,4.1,0),null,0,swing(t));
            Vec3 grip=bell.add(0,1.02,0);
            fx.line(grip,bell.add(0,5.5,0),ICE,.12);
            fx.ring(grip,.24,ICE);
            fx.dot(grip,.19,ICE);
        }
        if(t<0 || t>72) return;
        Vec3 dir=roof==null?new Vec3(1,0,0):flat(roof.subtract(bell));
        if(t==0) fx.cue(Fx.Cue.LINK,bell.add(0,.35,0),
                (blueSpan==null?bell.add(dir.scale(38)):blueSpan).add(0,.35,0),ICE,29);
        if(t==26) sound(p,p.position().add(dir.scale(10)),SoundEvents.HORSE_GALLOP,.72f);
        if(t==36) hint(p,"§b蓝纹回转  §f·  跟着它跑回钟下",57);
        if(draw) {
            double radius=1+8*(1-abs(36-t)/36.);
            fx.ring(bell,radius,ICE);
            for(int j=0;j<8;j++) {
                Vec3 out=new Vec3(cos(j*PI/4),0,sin(j*PI/4));
                fx.line(bell.add(out.scale(.6)),bell.add(out.scale(radius)),0x467bc2,.055);
                fx.dot(bell.add(out.scale(radius)),.21,ICE);
            }
        }
        if(t==72 && near(bell,p.position(),3,3)) {
            fx.burst(bell,ICE);
            sound(p,bell,SoundEvents.AMETHYST_BLOCK_CHIME,1.28f);
        }
    }
    private void preview(ServerPlayer p,Fx fx,int t,boolean draw) {
        Vec3 side=along.cross(UP);
        Vec3 a=wall.subtract(side.scale(4)), b=wall.add(side.scale(4));
        switch(chosen) {
            case 0 -> {
                if(draw && t<55) for(int s:new int[]{-1,1}) {
                    var mid=wall.subtract(along.scale(t*.11));
                    fx.shape(Fx.Kind.SPEARS,mid.add(side.scale(1.7*s)),mid.add(side.scale(5*s)),GOLD,1);
                }
            }
            case 1 -> {
                if(t%24==0 && t<72) {
                    fx.cue(Fx.Cue.HORSE,t==24?b:a,t==24?a:b,ICE,22);
                    fx.cue(Fx.Cue.WAVE,wall,wall.subtract(along.scale(8)),GOLD,20);
                }
            }
            case 2 -> {
                if(t==0 || t==36) {
                    fx.cue(Fx.Cue.SHIELD,t==0?a:b,t==0?b:a,t==0?ICE:0x75ffa8,36);
                    fx.cue(Fx.Cue.WAVE,wall,t==0?b:a,ICE,24);
                }
            }
            case 3 -> {
                Vec3 top=wall.add(0,min(5,headroom*.63),0);
                if(t%14==0 && t<42) fx.cue(Fx.Cue.PIN,wall.add(0,min(9,headroom),0),t==0?a:t==14?b:top,PINK,12);
                if(draw && t>=40) { fx.line(a,b,PINK); fx.line(b,top,PINK); fx.line(top,a,PINK); }
            }
            case 4 -> {
                double lift=min(3,headroom-1.9);
                if(t==0) fx.cue(Fx.Cue.SOLAR,a,a.add(0,lift,0),GOLD,66);
                if(t==12) fx.cue(Fx.Cue.LUNAR,b,b.add(0,lift,0),ICE,54);
                if(t==27 || t==44) fx.cue(Fx.Cue.BOLT,(t==27?a:b).add(0,lift,0),wall,t==27?GOLD:ICE,9);
            }
            case 5 -> {
                if(t%17==0 && t<51) {
                    var start=t==0?a:t==17?b:a.add(0,3,0);
                    fx.cue(Fx.Cue.HORSE,start,t==17?a:b,ICE,16);
                    sound(p,wall,SoundEvents.HORSE_GALLOP,.76f+t*.01f);
                }
                if(t==55) {
                    Vec3 dust=wall.add(0,-1.92,0);
                    fx.crash(dust.add(0,7,0),dust,GOLD,21);
                    sound(p,dust,SoundEvents.GENERIC_EXPLODE,.77f);
                }
            }
        }
    }
}
