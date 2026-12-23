package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import io.netty.handler.codec.DecoderException;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** One bounded geometric batch per observer per tick. All hit tests run on the server. */
@Mod.EventBusSubscriber(modid = TwfFinalBoss.ID)
final class Fx {
    enum Kind {
        LINE(true), RING(false), DOT(false), BURST(false), STRIP(true), SPEARS(true),
        SHADE(true), THORNS(true), WIND(false), CLOCK(false), FLAG(false), RUNNER(true),
        WING(true), ORB(false), SIGIL(false), SPIRAL(false), FAN(false), LANCE(true), ECHO(false), DIVE(true), SALVO(true), FEATHERS(true), PRISM(true), QUAKE(false),
        AIRSPACE(true), SKY_PATH(true), SKY_BLADE(true), SKY_LANCE(true), SKY_SPHERE(false), SKY_BEACON(false), AFTERSHOCK(true),
        SKY_SHELL(true), SKY_GATE(true), COMET(true), SKY_WEAVE(true), SKY_BELT(true),
        HUNTER(true), HUNTER_MARK(true), HUNTER_HIT(true), HUNTER_ALERT(true), LAST_STAND(false), LAST_THREAD(true), LAST_DART(true), LAST_FIELD(true), PATROL_SEEKER(true), PATROL_BLUE(true), RIFT_WALL(true), LAST_RIDE(true),
        OUTBOUND(true), HOLLOW_BELL(false), RELIC_MOULD(false), CASTLE_TOLL(true), CLAPPER(true), RITE(true), NOVA(true),
        OATH(true);
        final boolean end;
        Kind(boolean end) { this.end=end; }
    }
    enum Cue { BOLT, ARC, LINK, WAVE, HORSE, IMPACT, RIFT, SHOCK, SOLAR, LUNAR, STAMP, DRAW, SHIELD, BOUNCE, SHELL, VOLLEY, HOOF, PIN, HOLLOW,
               CRASH, PLUNGE, DART, HEAVY_DART, RETURN, SWEEP, THUNDER_SWEEP, VERDICT }
    record Shape(Kind kind, Vec3 a, Vec3 b, int color, double width) {}
    record Path(Cue kind, Vec3 from, Vec3 to, int color, int duration) {}
    record Scene(int owner, int power, int radius, int occupied, List<Vec3> sites) {
        static final int CASTLE_ROOF=1<<6, AIRBORNE=1<<7; // bits 0..5 are site occupancy
        int radius(int slot) { return slot==0 ? radius : (occupied&CASTLE_ROOF)!=0 && slot!=4 ? 3 : 5; }
    }
    static final int MAX_SHAPES=192, MAX_PATHS=48;
    record Frame(List<Shape> shapes,List<Path> paths,Scene scene) {
        private static final Kind[] KINDS=Kind.values();
        private static final Cue[] CUES=Cue.values();
        private static final int MAX_SITES=6;
        Frame(List<Shape> shapes) { this(shapes,List.of(),null); }
        private static void writePoint(FriendlyByteBuf buf, Vec3 v, Vec3 ref) {
            buf.writeFloat((float)(v.x-ref.x)).writeFloat((float)(v.y-ref.y)).writeFloat((float)(v.z-ref.z));
        }
        private static Vec3 readPoint(FriendlyByteBuf buf, Vec3 ref) {
            return ref.add(buf.readFloat(), buf.readFloat(), buf.readFloat());
        }
        // Each frame is independent, including a late observer's first volley. The low
        // byte is the type plus one, or zero to repeat the previous type and style.
        // Only a reused start needs a second VarInt byte, replacing three floats.
        private static int startTag(Vec3 v,Vec3 ref,Vec3 previousStart,Vec3 previousEnd) {
            if(v.equals(ref)) return 1<<8;
            if(v.equals(previousEnd)) return 2<<8;
            if(v.equals(previousStart)) return 3<<8;
            return 0;
        }
        private static Vec3 readStart(FriendlyByteBuf buf,int tag,Vec3 ref,Vec3 previousStart,Vec3 previousEnd) {
            Vec3 v=switch(tag>>>8) {
                case 0 -> readPoint(buf,ref);
                case 1 -> ref;
                case 2 -> previousEnd;
                case 3 -> previousStart;
                default -> null;
            };
            if(v==null) throw new DecoderException("Invalid FX point reference");
            return v;
        }
        // Tower centres are generally integral offsets. Use bytes only when exact.
        private static boolean compactSites(List<Vec3> sites,Vec3 ref) {
            for(Vec3 v:sites) {
                double x=v.x-ref.x,y=v.y-ref.y,z=v.z-ref.z;
                if(x!=(byte)x || y!=(byte)y || z!=(byte)z) return false;
            }
            return true;
        }
        void write(FriendlyByteBuf buf) {
            int sites=scene==null?-1:scene.sites.size();
            if(shapes.size()>MAX_SHAPES || paths.size()>MAX_PATHS || sites>MAX_SITES)
                throw new IllegalArgumentException("Oversized FX frame");
            Vec3 ref = !shapes.isEmpty()?shapes.get(0).a:!paths.isEmpty()?paths.get(0).from:
                    sites>0?scene.sites.get(0):Vec3.ZERO;
            boolean compact=sites>0 && compactSites(scene.sites,ref);
            buf.writeByte(shapes.size()).writeByte(paths.size()).writeByte((sites+1)|(compact?128:0));
            if(!shapes.isEmpty() || !paths.isEmpty() || sites>0)
                buf.writeDouble(ref.x).writeDouble(ref.y).writeDouble(ref.z);
            Shape previous=null;
            for(Shape s:shapes) {
                int start=startTag(s.a,ref,previous==null?null:previous.a,previous==null?null:previous.b);
                boolean repeat=previous!=null && previous.kind==s.kind && previous.color==s.color
                        && Double.doubleToLongBits(previous.width)==Double.doubleToLongBits(s.width);
                buf.writeVarInt(start|(repeat?0:s.kind.ordinal()+1));
                if(!repeat) buf.writeInt(s.color).writeFloat((float)s.width);
                if(start==0) writePoint(buf,s.a,ref);
                if(s.kind.end) writePoint(buf,s.b,ref);
                previous=s;
            }
            Path prior=null;
            for(Path p:paths) {
                int start=startTag(p.from,ref,prior==null?null:prior.from,prior==null?null:prior.to);
                boolean repeat=prior!=null && prior.kind==p.kind && prior.color==p.color && prior.duration==p.duration;
                buf.writeVarInt(start|(repeat?0:p.kind.ordinal()+1));
                if(!repeat) buf.writeInt(p.color).writeByte(Math.max(1,Math.min(240,p.duration)));
                if(start==0) writePoint(buf,p.from,ref);
                writePoint(buf,p.to,ref);
                prior=p;
            }
            if(scene!=null) {
                buf.writeVarInt(scene.owner).writeByte(scene.power).writeByte(scene.radius).writeByte(scene.occupied);
                for(Vec3 v:scene.sites) {
                    if(compact) buf.writeByte((int)(v.x-ref.x)).writeByte((int)(v.y-ref.y)).writeByte((int)(v.z-ref.z));
                    else writePoint(buf,v,ref);
                }
            }
        }
        static Frame read(FriendlyByteBuf buf) {
            int ns=buf.readUnsignedByte(),np=buf.readUnsignedByte(),flags=buf.readUnsignedByte();
            int sites=(flags&127)-1;
            boolean compact=(flags&128)!=0;
            if(ns>MAX_SHAPES || np>MAX_PATHS || sites>MAX_SITES || compact && sites<=0)
                throw new DecoderException("Invalid FX counts");
            Vec3 ref=ns>0 || np>0 || sites>0?new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()):Vec3.ZERO;
            List<Shape> shapes=ns==0?List.of():new ArrayList<>(ns);
            Shape previous=null;
            for(int i=0;i<ns;i++) {
                int tag=buf.readVarInt(),type=tag&255;
                if(type>KINDS.length || type==0 && previous==null) throw new DecoderException("Invalid FX shape");
                Kind kind=type==0?previous.kind:KINDS[type-1];
                int color=type==0?previous.color:buf.readInt();
                double width=type==0?previous.width:buf.readFloat();
                Vec3 a=readStart(buf,tag,ref,previous==null?null:previous.a,previous==null?null:previous.b);
                previous=new Shape(kind,a,kind.end?readPoint(buf,ref):null,color,width);
                shapes.add(previous);
            }
            List<Path> paths=np==0?List.of():new ArrayList<>(np);
            Path prior=null;
            for(int i=0;i<np;i++) {
                int tag=buf.readVarInt(),type=tag&255;
                if(type>CUES.length || type==0 && prior==null) throw new DecoderException("Invalid FX path");
                Cue kind=type==0?prior.kind:CUES[type-1];
                int rgb=type==0?prior.color:buf.readInt();
                int duration=type==0?prior.duration:Math.max(1,Math.min(240,buf.readUnsignedByte()));
                Vec3 from=readStart(buf,tag,ref,prior==null?null:prior.from,prior==null?null:prior.to);
                prior=new Path(kind,from,readPoint(buf,ref),rgb,duration);
                paths.add(prior);
            }
            Scene scene=null;
            if(sites>=0) {
                int owner=buf.readVarInt(),power=buf.readByte(),radius=buf.readByte(),occupied=buf.readUnsignedByte();
                var points=new ArrayList<Vec3>(sites);
                for(int i=0;i<sites;i++) points.add(compact?ref.add(buf.readByte(),buf.readByte(),buf.readByte()):readPoint(buf,ref));
                scene=new Scene(owner,power,radius,occupied,points);
            }
            return new Frame(shapes,paths,scene);
        }
    }
    // Tower bystanders need just the active spears. Never overwrite their own arena or HUD.
    record Exterior(int age,Frame frame) {
        void write(FriendlyByteBuf buf) { buf.writeByte(age); frame.write(buf); }
        static Exterior read(FriendlyByteBuf buf) { return new Exterior(buf.readUnsignedByte(),Frame.read(buf)); }
    }
    static Consumer<Exterior> outside=packet -> {};
    static Consumer<RangeStats> range=packet -> {};
    static void scoreboard(ServerPlayer p,RangeStats stats) {
        if(p.connection!=null && p.connection.connection.isConnected())
            CHANNEL.send(PacketDistributor.PLAYER.with(()->p),stats);
    }
    static void exterior(ServerPlayer p,int age,Scene scene,List<Path> paths) {
        if(p.connection!=null && p.connection.connection.isConnected())
            CHANNEL.send(PacketDistributor.PLAYER.with(()->p),
                    new Exterior(age,new Frame(List.of(),List.copyOf(paths),scene)));
    }
    static Consumer<Frame> receive = frame -> {};
    private static final class Batch {
        final List<Shape> shapes=new ArrayList<>();
        final List<Path> paths=new ArrayList<>();
        Scene scene;
        Frame snapshot() { return new Frame(List.copyOf(shapes),List.copyOf(paths),scene); }
        boolean matches(Batch other) {
            return scene==other.scene && shapes.equals(other.shapes) && paths.equals(other.paths);
        }
    }
    // Keep observers queued together in the order in which their party was visited.
    private static final Map<ServerPlayer,Batch> OUT = new LinkedHashMap<>();
    static Frame take(ServerPlayer player) {
        Batch batch=OUT.remove(player);
        return batch==null?new Frame(List.of()):batch.snapshot();
    }
    // The attack clock and mounted poses must match on both sides.
    private static final String PROTOCOL="30";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"knight_fx"),
            () -> PROTOCOL,PROTOCOL::equals,PROTOCOL::equals);
    static void init() {
        CHANNEL.messageBuilder(Frame.class,0,NetworkDirection.PLAY_TO_CLIENT).encoder(Frame::write)
                .decoder(Frame::read).consumerMainThread((frame,ctx) -> receive.accept(frame)).add();
        CHANNEL.messageBuilder(Exterior.class,1,NetworkDirection.PLAY_TO_CLIENT).encoder(Exterior::write)
                .decoder(Exterior::read).consumerMainThread((packet,ctx) -> outside.accept(packet)).add();
        CHANNEL.messageBuilder(RangeStats.class,2,NetworkDirection.PLAY_TO_CLIENT).encoder(RangeStats::write)
                .decoder(RangeStats::read).consumerMainThread((packet,ctx) -> range.accept(packet)).add();
    }
    private final List<ServerPlayer> viewers;
    Fx(List<ServerPlayer> viewers) { this.viewers = viewers; }
    static Fx of(ServerPlayer p) { return new Fx(List.of(p)); }
    private static Batch batch(ServerPlayer p) { return OUT.computeIfAbsent(p,k->new Batch()); }
    private void send(Shape s) {
        for (var p:viewers) {
            var list=batch(p).shapes;
            if (list.size()<MAX_SHAPES) list.add(s);
        }
    }
    void shape(Kind kind,Vec3 a,Vec3 b,int rgb,double width) {
        send(new Shape(kind,a,b,rgb,width));
    }
    // Separate budget so a dense telegraph never displaces the origin of a strike.
    void cue(Cue kind, Vec3 from, Vec3 to, int rgb,int duration) {
        var path=new Path(kind,from,to,rgb,Math.max(1,Math.min(240,duration)));
        for (var p:viewers) {
            var list=batch(p).paths;
            if (list.size()<MAX_PATHS) list.add(path);
        }
    }
    // One authoritative contact replaces per-fragment packets. The client owns every debris trajectory.
    void crash(Vec3 before,Vec3 contact,int rgb,int life) {
        cue(Cue.CRASH,before,contact,rgb,life);
    }
    void dive(Vec3 source,Vec3 target,double radius,double progress) {
        shape(Kind.DIVE,source,target,(int)Math.round(radius*10),progress);
    }
    void scene(Scene scene) { for (var p:viewers) batch(p).scene=scene; }
    void line(Vec3 a,Vec3 b,int color) { line(a,b,color,.09); }
    void line(Vec3 a,Vec3 b,int color,double width) { send(new Shape(Kind.LINE,a,b,color,width)); }
    void ring(Vec3 a,double radius,int color) { send(new Shape(Kind.RING,a,null,color,radius)); }
    void dot(Vec3 a,double radius,int color) { send(new Shape(Kind.DOT,a,null,color,radius)); }
    void burst(Vec3 a,int color) { send(new Shape(Kind.BURST,a,null,color,1)); }
    void strip(Vec3 a,Vec3 b,double width,int color) { send(new Shape(Kind.STRIP,a,b,color,width)); }

    @SubscribeEvent
    public static void flush(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        // Forge encodes immediately and writes a fresh slice for each connection.
        // A personal warning or a different scene always breaks the shared run.
        Batch previous=null;
        Packet<?> packet=null;
        for(var entry:OUT.entrySet()) {
            ServerPlayer p=entry.getKey();
            if(p.isRemoved() || p.connection==null || !p.connection.connection.isConnected()) continue;
            Batch batch=entry.getValue();
            if(previous==null || !batch.matches(previous)) {
                // These lists retire with the batch at the end of this flush.
                packet=CHANNEL.toVanillaPacket(new Frame(batch.shapes,batch.paths,batch.scene),NetworkDirection.PLAY_TO_CLIENT);
                previous=batch;
            }
            p.connection.send(packet);
        }
        OUT.clear();
    }
    @SubscribeEvent
    public static void stop(ServerStoppedEvent e) { OUT.clear(); }
}
