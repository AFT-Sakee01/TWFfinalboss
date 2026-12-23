package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class KineticFxTests {
    private static final int[] MOVES = {1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,
            101,104,107,108,301,302,303,304,305,306};

    private static boolean same(Vec3 a, Vec3 b) {
        // Relative points use floats. A missing optional endpoint must not turn into a zero vector.
        return a==null ? b==null : b!=null && a.distanceToSqr(b)<1e-8;
    }

    private static int roundTrip(GameTestHelper h, FriendlyByteBuf buf, Fx.Frame frame, String where) {
        h.assertTrue(frame.shapes().size()<Fx.MAX_SHAPES && frame.paths().size()<Fx.MAX_PATHS,
                where+" filled a batch to the truncation limit");
        buf.clear();
        frame.write(buf);
        int size=buf.readableBytes();
        Fx.Frame read=Fx.Frame.read(buf);
        h.assertTrue(!buf.isReadable() && read.shapes().size()==frame.shapes().size()
                && read.paths().size()==frame.paths().size(),where+" payload length");
        for (int i=0;i<read.shapes().size();i++) {
            var a=frame.shapes().get(i);
            var b=read.shapes().get(i);
            h.assertTrue(a.kind()==b.kind() && a.color()==b.color() && Double.isFinite(b.width())
                    && (float)a.width()==b.width() && same(a.a(),b.a()) && same(a.b(),b.b()),where+" shape "+i);
        }
        for (int i=0;i<read.paths().size();i++) {
            var a=frame.paths().get(i);
            var b=read.paths().get(i);
            h.assertTrue(a.kind()==b.kind() && a.color()==b.color() && a.duration()==b.duration()
                    && same(a.from(),b.from()) && same(a.to(),b.to()),where+" path "+i);
        }
        var a=frame.scene();
        var b=read.scene();
        if (a==null) h.assertTrue(b==null,where+" unexpected scene");
        else {
            h.assertTrue(b!=null && a.owner()==b.owner() && a.power()==b.power() && a.radius()==b.radius()
                    && a.occupied()==b.occupied() && a.sites().size()==b.sites().size(),where+" scene");
            for (int i=0;i<a.sites().size();i++)
                h.assertTrue(same(a.sites().get(i),b.sites().get(i)),where+" site "+i);
        }
        // Fx.take synthesizes an empty frame for idle ticks. Fx.flush sends no packet then.
        return a==null && frame.shapes().isEmpty() && frame.paths().isEmpty()?0:size;
    }

    // Protocol 28 used three doubles, two collection lengths, a nullable marker and
    // three floats per point. Measure both formats on exactly the same cast samples.
    private static int previousSize(Fx.Frame frame) {
        var scene=frame.scene();
        if(scene==null && frame.shapes().isEmpty() && frame.paths().isEmpty()) return 0;
        int bytes=25+VarInt.getByteSize(frame.shapes().size())+VarInt.getByteSize(frame.paths().size());
        for(var s:frame.shapes()) bytes+=s.kind().end?33:21;
        for(var p:frame.paths()) bytes+=29+VarInt.getByteSize(p.duration());
        if(scene!=null) bytes+=VarInt.getByteSize(scene.owner())+4+12*scene.sites().size();
        return bytes;
    }

    private static IntSummaryStatistics run(GameTestHelper h, FriendlyByteBuf buf, int id, boolean counter,
                                             IntSummaryStatistics previous) {
        var level=h.getLevel();
        var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"FxWitness"));
        Vec3 c=h.absoluteVec(new Vec3(10.5,1,10.5));
        p.setPos(c);
        p.setOnGround(true);
        var boss=KnightRegistry.KNIGHT.get().create(level);
        var stats=new IntSummaryStatistics();
        try {
            // Use all six site coordinates in scene frames, as in a live castle encounter.
            boss.prepare(new TowerArena(level,c,10,true),id);
            h.assertTrue(boss.join(p),"FX admission "+id);
            p.setPos(id==5 || id==6 ? c : c.add(0,0,3));
            boss.countdown=0;
            boolean outgoing=false, spear=false, sun=false, moon=false, spiral=false;
            int horses=0, poses=0, shells=0, echoes=0, seeds=0;
            boolean pins=id==7 || id==107, plunge=id==4 || id==104 || id==18;
            int lockTick=id==104?4:20, impactTick=id==104?20:40;
            Vec3 firstTip=null, locked=id==18?c:null, before=null;
            int crashes=0, salvos=0;
            double travel=0;
            for (int t=0;t<240;t++) {
                // Exercise non-degenerate pin links and a full recorded trail.
                if (id==15 && t<60) p.setPos(c.add((t-30)*.16,0,3));
                if (pins) p.setPos(c.add(4*Math.sin(t*.05),0,4*Math.cos(t*.05)));
                if ((id==104 || id==4) && t==lockTick) locked=p.position();
                if ((id==4 || id==104) && t==lockTick+1) p.setPos(c.add(4,0,7)); // Leave the locked target before impact.
                if (counter && t==3) h.assertTrue(!boss.hurt(p.damageSources().playerAttack(p),1),
                        "Frontal hit should arm the counter without damaging the knight");
                boss.tickCount++;
                boss.tick();
                if (pins && t%32==0 && t<96) locked=boss.aim.predict(p,5,0);
                String where="FX "+id+" tick "+t;
                Fx.Frame frame=Fx.take(p);
                stats.accept(roundTrip(h,buf,frame,where));
                if(!counter) previous.accept(previousSize(frame));
                if (t==0) h.assertTrue(frame.scene()!=null && frame.scene().sites().size()==6,where+" no arena");
                if (id==4 || id==104)
                    h.assertTrue(frame.shapes().stream().noneMatch(s->s.kind()==Fx.Kind.SIGIL),where+" obsolete bell plate");
                if (id==8 || id==108)
                    h.assertTrue(frame.shapes().stream().noneMatch(s->s.kind()==Fx.Kind.SHADE),where+" obsolete shadow lane");
                if((id==4 || id==104) && t>=lockTick && (t&1)==0) {
                    double progress=(t-lockTick)/(double)(impactTick-lockTick);
                    var mark=frame.shapes().stream().filter(s->s.kind()==Fx.Kind.DIVE).findFirst().orElseThrow();
                    h.assertTrue(same(mark.b(),locked) && Math.abs(mark.width()-progress)<1e-6 && mark.color()==(id==104?-30:30),
                            where+" plunge tell lost its target or clock");
                    if(id==104 && t<impactTick)
                        h.assertTrue(frame.shapes().stream().noneMatch(s->s.kind()==Fx.Kind.LINE),where+" static fracture");
                }
                if(pins && (t==74 || t==76 || t==86 || t==88)) {
                    boolean linked=frame.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.STRIP);
                    h.assertTrue(linked==(t>=(id==7?76:88)),where+" mistimed pin links");
                }
                if(id==303) {
                    boolean seed=frame.paths().stream().anyMatch(pth->pth.kind()==Fx.Cue.ARC);
                    boolean shot=frame.paths().stream().anyMatch(pth->pth.kind()==Fx.Cue.BOLT);
                    h.assertTrue(seed==(t==0 || t==30) && shot==(t==12 || t==42),where+" mistimed prism");
                    for(var path:frame.paths()) if(path.kind()==Fx.Cue.ARC || path.kind()==Fx.Cue.BOLT)
                        h.assertTrue(path.duration()==(seed?6:8) && same(path.from(),boss.origin()),
                                where+" prism detached from lance");
                    if(t==20 || t==50) {
                        var panel=frame.shapes().stream().filter(s->s.kind()==Fx.Kind.PRISM).findFirst().orElseThrow();
                        h.assertTrue((panel.color()>>>24)==20,where+" prism flash missed strike");
                    }
                }
                if (counter && t>=3 && t<25)
                    h.assertTrue(boss.motionTime(boss.tickCount)==40+t-3,where+" detached counter animation");
                if (counter && (t==4 || t==25)) {
                    var cue=t==4 ? Fx.Cue.DRAW : Fx.Cue.LINK;
                    h.assertTrue(frame.paths().stream().anyMatch(path->path.kind()==cue),where+" missing "+cue);
                }
                // A plunge lands on the tick the server clears the cast. Check that last frame too.
                for (var path:frame.paths()) {
                    if ((pins && path.kind()==Fx.Cue.PIN) || (plunge && path.kind()==Fx.Cue.PLUNGE)) {
                        int launch=pins?32*crashes:id==18?95:impactTick-9;
                        int duration=pins?12:id==18?15:10;
                        h.assertTrue(before==null && t==launch && path.duration()==duration && same(locked,path.to()),
                                where+" wrong flight lock");
                        before=PatternGeometry.trajectory(path.kind(),path.from(),path.to(),(duration-1.)/duration);
                    }
                    if (path.kind()==Fx.Cue.SWEEP || path.kind()==Fx.Cue.THUNDER_SWEEP) {
                        h.assertTrue(pins && t==32*salvos && (id==107)==(path.kind()==Fx.Cue.THUNDER_SWEEP)
                                && same(boss.origin(),path.from()) && frame.paths().stream().anyMatch(pth->
                                pth.kind()==Fx.Cue.PIN && same(pth.from(),path.from()) && pth.duration()==12),
                                where+" detached castle barrage");
                        salvos++;
                    }
                    if (path.kind()!=Fx.Cue.CRASH) continue;
                    h.assertTrue(id!=1,where+" spear wall should reuse VOLLEY for its terminal impact");
                    if (!pins && !plunge) continue;
                    int contact=pins?12+32*crashes:id==18?109:impactTick;
                    h.assertTrue(t==contact && same(locked,path.to()),where+" impact missed lock");
                    h.assertTrue(same(before,path.from()) && path.from().y>path.to().y && path.duration()>1,
                            where+" impact detached from incoming flight");
                    before=null;
                    crashes++;
                }
                if (boss.cast==null) break; // Landing DRAW alone cannot satisfy the outgoing-attack check.
                h.assertTrue(boss.motion()==id && boss.cast.id==id,where+" wrong synchronized motion");
                for (var path:frame.paths()) {
                    outgoing |= path.kind()!=Fx.Cue.DRAW && path.kind()!=Fx.Cue.CRASH && path.from().distanceToSqr(path.to())>.01;
                    if (path.kind()==Fx.Cue.VOLLEY || path.kind()==Fx.Cue.HOOF) {
                        int pass=t%(id==101?49:70);
                        h.assertTrue(pass==PatternGeometry.WALL_FORM
                                && path.duration()==(id==1?55:id==2?62:24),where+" wrong wall timing");
                        if(id==101) h.assertTrue(pass+SpearFlight.release(path)==19 && SpearFlight.crossing(path)==15,
                                where+" client and server disagree on the advanced volley");
                        spear=true;
                    }
                    if (path.kind()==Fx.Cue.BOUNCE || path.kind()==Fx.Cue.SHELL) {
                        h.assertTrue(path.duration()==(id==304?10:13),where+" projectile in flight too long");
                        if (shells%3==0 || id==306) h.assertTrue(same(path.from(),boss.origin()),where+" detached shell");
                        shells++;
                    }
                    if (id>=200 && id<=207 && path.kind()==Fx.Cue.LINK) {
                        h.assertTrue(t==0 || t==64,where+" wrong echo onset");
                        h.assertTrue(same(path.from(),boss.origin()) || Math.abs(path.from().distanceTo(p.getEyePosition())-EchoThrows.DEPTH)<.002,
                                where+" echo did not come from lance or projecting rift");
                        seeds++;
                    }
                    if (id==18 && path.kind()==Fx.Cue.HORSE) {
                        h.assertTrue(t==10+30*horses && path.duration()==5,where+" wrong horse charge");
                        horses++;
                    }
                    if (path.kind()==Fx.Cue.SOLAR) sun=true;
                    if (path.kind()==Fx.Cue.LUNAR && t==40) moon=true;
                }
                for (var shape:frame.shapes()) {
                    if (shape.kind()==Fx.Kind.ECHO) {
                        int projected=t<14?t*5:t+56;
                        h.assertTrue(shape.color()==id-200 && shape.width()==projected && projected>=4
                                && (projected<118 || projected>=124),where+" wrong echo keyframe");
                        if (t==44 || t==104) echoes++;
                    }
                    if (shape.kind()==Fx.Kind.SPIRAL && t==10) spiral=true;
                }
                if (id==5 || id==6 && !counter) {
                    h.assertTrue(boss.aspect()==0 && !boss.flying() && boss.motionTime(boss.tickCount)==t
                            && frame.paths().isEmpty() && frame.shapes().isEmpty(),where+" expected pose-only melee");
                    Vec3 tip=id==5 ? boss.origin():boss.shieldSocket();
                    if (firstTip==null) firstTip=tip;
                    travel=Math.max(travel,tip.distanceTo(firstTip));
                    h.assertTrue(tip.y>boss.getY() && tip.distanceTo(boss.position())<8,where+" invalid weapon joint");
                    poses++;
                }
            }
            h.assertTrue(boss.cast==null && boss.movingBetweenCasts() && KnightTransit.from(boss.motion())==id
                    && KnightTransit.to(boss.motion())==0,"Lost outgoing pose "+id);
            int returnTicks=KnightTransit.duration(boss.motion());
            h.assertTrue(returnTicks<=37,"Return duration "+id);
            for(int step=0;step<returnTicks;step++) {
                boss.tickCount++;
                boss.tick();
                Fx.Frame frame=Fx.take(p);
                h.assertTrue(frame.paths().isEmpty(),"Unexpected attack path on landing "+id);
            }
            h.assertTrue(boss.cast==null && boss.motion()==0,"FX cast did not end "+id);
            if (counter) h.assertTrue(stats.getCount()==26,"Unexpected guard counter timing");
            else if (id==5) h.assertTrue(poses==25 && travel>3,"Missing embodied sweep");
            else if (id==6) h.assertTrue(poses==39,"Missing guard pose");
            else h.assertTrue(outgoing,"Missing attack path for "+id);
            if (id>=200 && id<=207) h.assertTrue(seeds==2 && echoes==2,"Missing echo wave "+id);
            if (id==304 || id==306) h.assertTrue(shells==(id==304?6:3),"Missing shell "+id);
            if (id==1 || id==2 || id==101) h.assertTrue(spear,"Missing lance wall windup");
            if (pins) h.assertTrue(salvos==3,"Expected one panoramic seed per pin");
            if (pins || plunge) h.assertTrue(crashes==(pins?3:1) && before==null,"Wrong landing count for "+id+": "+crashes);
            if (id==18) h.assertTrue(horses==3,"Missing mounted charge");
            if (id==108) h.assertTrue(sun && moon,"Missing day/night handover");
            if (id==305) h.assertTrue(spiral,"Missing spiral emitter");
            h.assertTrue(stats.getMax()<=2048 && stats.getAverage()<=512,"Excess FX bytes "+id+" "+stats);
            return stats;
        } finally {
            boss.discard();
            Fx.take(p);
        }
    }

    private static String summary(IntSummaryStatistics stats) {
        return String.format(Locale.ROOT,"%d/%.1f",stats.getMax(),stats.getAverage());
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void knightEchoFx(GameTestHelper h) {
        var total=new IntSummaryStatistics();
        var previous=new IntSummaryStatistics();
        var buf=new FriendlyByteBuf(Unpooled.buffer(256,4096));
        try {
            for(var pattern:EchoPattern.values()) total.combine(run(h,buf,200+pattern.ordinal(),false,previous));
        } finally {
            buf.release();
        }
        LogUtils.getLogger().info("Knight echo FX encoded bytes/player/tick (peak/mean, quiet ticks included): 8 patterns, {} ticks, all={}, v28={}",
                total.getCount(),summary(total),summary(previous));
        h.assertTrue(total.getSum()<previous.getSum(),"Echo FX payload regression");
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_range")
    public static void knightKineticFx(GameTestHelper h) {
        var total=new IntSummaryStatistics();
        var previous=new IntSummaryStatistics();
        var detail=new StringBuilder();
        var buf=new FriendlyByteBuf(Unpooled.buffer(256,4096));
        try {
            for (int id:MOVES) {
                var stats=run(h,buf,id,false,previous);
                total.combine(stats);
                if (id==1 || id==7 || id==107 || id==18 || id==108 || id==305)
                    detail.append("  ").append(id).append('=').append(summary(stats));
            }
            run(h,buf,6,true,previous); // Separate branch: stimulus-dependent counter, excluded from the 28-move average.
        } finally {
            buf.release();
        }
        LogUtils.getLogger().info("Knight FX encoded bytes/player/tick (peak/mean, quiet ticks included): {} skills, {} ticks, all={}, v28={}{}",
                MOVES.length,total.getCount(),summary(total),summary(previous),detail);
        h.assertTrue(total.getSum()<previous.getSum(),"Knight FX payload regression");
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void compactFrames(GameTestHelper h) {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            Vec3 ref=new Vec3(29000000.5,128,-29000000.5);
            var sites=List.of(ref,ref.add(-128,127,0),ref.add(1,-31,127));
            var scene=new Fx.Scene(321,3,24,255,sites);
            var shapes=new ArrayList<Fx.Shape>();
            var paths=new ArrayList<Fx.Path>();
            for(int i=0;i<Fx.MAX_SHAPES;i++)
                shapes.add(new Fx.Shape(Fx.Kind.LINE,ref.add(i,0,0),ref.add(i+1,0,0),0xff234567,.125));
            for(int i=0;i<Fx.MAX_PATHS;i++)
                paths.add(new Fx.Path(Fx.Cue.BOLT,ref.add(1,2,3),ref.add(i,0,5),0xff234567,240));
            var frame=new Fx.Frame(shapes,paths,scene);
            frame.write(buf);
            int bytes=buf.readableBytes();
            h.assertTrue(bytes<previousSize(frame)/2 && frame.equals(Fx.Frame.read(buf)) && !buf.isReadable(),
                    "Dense trail, fork, far-world precision or airborne mask mismatch");
            LogUtils.getLogger().info("Knight FX dense frame bytes (192 connected lines, 48 forked paths): {} vs v28 {}",bytes,previousSize(frame));
            roundTrip(h,buf,new Fx.Frame(List.of(),List.of(),new Fx.Scene(1,1,10,0,
                    List.of(ref,ref.add(128,.125,0)))),"Non-integral or distant sites");
            for(int[] invalid:new int[][]{{193,0,0},{0,49,0},{0,0,8},{1,0,0},{0,1,0}}) {
                buf.clear();
                for(int n:invalid) buf.writeByte(n);
                // The first item cannot refer to the style of a previous frame.
                buf.writeZero(25);
                try {
                    Fx.Frame.read(buf);
                    h.fail("Accepted malformed FX frame");
                } catch(DecoderException expected) {}
            }
        } finally { buf.release(); }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_casts")
    public static void sharedAndPrivateFrames(GameTestHelper h) {
        var level=h.getLevel();
        var party=new ArrayList<ServerPlayer>();
        var sent=new ArrayList<Packet<?>>();
        for(int i=0;i<3;i++) {
            var player=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"FxView"+i),ClientInformation.createDefault());
            var sink=new Connection(PacketFlow.SERVERBOUND) {
                @Override public boolean isConnected() { return true; }
            };
            new ServerGamePacketListenerImpl(level.getServer(),sink,player,CommonListenerCookie.createInitial(player.getGameProfile(),false)) {
                @Override public void send(Packet<?> packet,PacketSendListener listener) { sent.add(packet); }
            };
            party.add(player);
        }
        sent.clear();
        new Fx(party).line(Vec3.ZERO,new Vec3(1,2,3),0x123456);
        Fx.of(party.get(2)).cue(Fx.Cue.VERDICT,Vec3.ZERO,new Vec3(2,3,4),0xff7788,16);
        h.runAfterDelay(1,()->{
            h.assertTrue(sent.size()==3 && sent.get(0)==sent.get(1) && sent.get(1)!=sent.get(2),
                    "Identical party frames must share an encoding, private frames must stay isolated");
            h.succeed();
        });
    }
}
