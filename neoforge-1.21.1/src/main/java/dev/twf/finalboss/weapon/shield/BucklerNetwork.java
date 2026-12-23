package dev.twf.finalboss.weapon.shield;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Nearby observers get shield keyframes, one whole fan at release and sparse contact reports. */
@EventBusSubscriber(modid = "twffinalboss")
public final class BucklerNetwork {

    enum Action { FLY, CATCH, PERFECT, CLEAR }

    record Frame(int owner, ResourceLocation dimension, Vec3 position, Vec3 motion, int hand,
                 int remaining, int cooldown, Action action) implements CustomPacketPayload {
        static final Type<Frame> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:mirror_buckler"));
        @Override public Type<Frame> type() { return TYPE; }

        static void writePoint(FriendlyByteBuf buf, Vec3 pos) {
            buf.writeDouble(pos.x).writeDouble(pos.y).writeDouble(pos.z);
        }

        static Vec3 readPoint(FriendlyByteBuf buf) {
            return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(owner).writeResourceLocation(dimension);
            writePoint(buf, position);
            writePoint(buf, motion);
            buf.writeByte(hand).writeByte(remaining).writeByte(cooldown);
            buf.writeEnum(action);
        }

        static Frame decode(FriendlyByteBuf buf) {
            return new Frame(buf.readVarInt(), buf.readResourceLocation(), readPoint(buf), readPoint(buf),
                    buf.readByte(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readEnum(Action.class));
        }
    }

    record Contacts(int owner, ResourceLocation dimension, boolean fan, List<MoonFan.Stop> stops, List<Vec3> hits) implements CustomPacketPayload {
        static final Type<Contacts> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:mirror_buckler_contacts"));
        @Override public Type<Contacts> type() { return TYPE; }

        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(owner).writeResourceLocation(dimension).writeBoolean(fan);
            buf.writeCollection(stops, (b, s) -> b.writeByte(s.lane()).writeFloat(s.time()));
            buf.writeCollection(hits, Frame::writePoint);
        }

        static Contacts decode(FriendlyByteBuf buf) {
            return new Contacts(buf.readVarInt(), buf.readResourceLocation(), buf.readBoolean(),
                    buf.readList(b -> new MoonFan.Stop(b.readUnsignedByte(), b.readFloat())),
                    buf.readList(Frame::readPoint));
        }
    }

    @SubscribeEvent
    public static void setup(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Frame.TYPE, StreamCodec.ofMember(Frame::encode, Frame::decode),
                (frame, context) -> BucklerClient.receive(frame));
        registrar.playToClient(Contacts.TYPE, StreamCodec.ofMember(Contacts::encode, Contacts::decode),
                (contacts, context) -> BucklerClient.receive(contacts));
    }

    private static void nearby(ServerPlayer owner, CustomPacketPayload message) {
        PacketDistributor.sendToPlayersNear(owner.serverLevel(), null,
                owner.getX(), owner.getY(), owner.getZ(), 52, message);
    }

    static void send(ServerPlayer owner, Vec3 at, Vec3 motion, int hand, int remaining, int cooldown, Action action) {
        nearby(owner, new Frame(owner.getId(), owner.level().dimension().location(),
                at, motion, hand, remaining, cooldown, action));
    }

    static void contacts(ServerPlayer owner, boolean fan, List<MoonFan.Stop> stops, List<Vec3> hits) {
        if (!stops.isEmpty() || !hits.isEmpty()) {
            nearby(owner, new Contacts(owner.getId(), owner.level().dimension().location(), fan, stops, hits));
        }
    }
}
