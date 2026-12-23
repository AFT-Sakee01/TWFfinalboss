package dev.twf.finalboss.boss;

import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The shared weapon pose rides the first personal update of each wave, including late joins. */
@EventBusSubscriber(modid="twffinalboss")
final class EchoNetwork {
    static Consumer<Frame> receive = frame -> {};
    private record PracticeThrow() implements CustomPacketPayload {
        static final Type<PracticeThrow> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("twffinalboss","practice_throw"));
        @Override public Type<PracticeThrow> type() { return TYPE; }
    }
    record Frame(EchoPattern pattern, int tick, Vec3 rift, boolean safety, EchoFront front, boolean practice) implements CustomPacketPayload {
        static final Type<Frame> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("twffinalboss","echo"));
        @Override public Type<Frame> type() { return TYPE; }
        Frame(EchoPattern pattern, int tick, Vec3 rift, boolean safety, EchoFront front) {
            this(pattern,tick,rift,safety,front,false);
        }
        void write(FriendlyByteBuf b) {
            b.writeEnum(pattern);
            b.writeShort(tick).writeByte((safety?1:0) | (front==null?0:front.finalPhase()?6:2) | (practice?8:0));
            b.writeNullable(rift,(buf,v) -> buf.writeFloat((float)v.x).writeFloat((float)v.y).writeFloat((float)v.z));
            if (front!=null) {
                Vec3 o=front.muzzle();
                b.writeDouble(o.x).writeDouble(o.y).writeDouble(o.z).writeFloat(front.yaw());
            }
        }
        static Frame read(FriendlyByteBuf b) {
            EchoPattern pattern = b.readEnum(EchoPattern.class);
            int t = b.readShort();
            int flags=b.readUnsignedByte();
            Vec3 rift=b.readNullable(buf -> new Vec3(buf.readFloat(),buf.readFloat(),buf.readFloat()));
            EchoFront front=(flags&2)==0 ? null : new EchoFront(
                    new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readFloat(),(flags&4)!=0);
            return new Frame(pattern,t,rift,(flags&1)!=0,front,(flags&8)!=0);
        }
    }

    @SubscribeEvent
    public static void setup(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("3");
        registrar.playToClient(Frame.TYPE, StreamCodec.ofMember(Frame::write, Frame::read),
                (frame, context) -> receive.accept(frame));
        // The server resolves and validates the current cast, target and aim.
        registrar.playToServer(PracticeThrow.TYPE, StreamCodec.unit(new PracticeThrow()),
                (request, context) -> EchoCast.practiceThrow((ServerPlayer)context.player()));
    }

    static void practiceThrow() { PacketDistributor.sendToServer(new PracticeThrow()); }

    static void send(ServerPlayer p,Frame frame) {
        if (p.connection!=null && p.connection.isAcceptingMessages())
            PacketDistributor.sendToPlayer(p,frame);
    }
}
