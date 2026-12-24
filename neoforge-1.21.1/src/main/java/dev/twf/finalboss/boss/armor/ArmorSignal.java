package dev.twf.finalboss.boss.armor;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.guard.StarGuard;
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

@EventBusSubscriber(modid=TwfFinalBoss.ID)
public final class ArmorSignal {
    private ArmorSignal() {}
    static Consumer<Frame> receive = frame -> {};
    private record Press() implements CustomPacketPayload {
        static final Type<Press> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, "armor_press"));
        @Override public Type<Press> type() { return TYPE; }
    }

    record Frame(int id, String cue, Vec3 origin, Vec3 vector, int a, int b) implements CustomPacketPayload {
        static final Type<Frame> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, "armor_signal"));
        @Override public Type<Frame> type() { return TYPE; }
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeUtf(cue, 32);
            buf.writeDouble(origin.x).writeDouble(origin.y).writeDouble(origin.z);
            buf.writeFloat((float)vector.x).writeFloat((float)vector.y).writeFloat((float)vector.z);
            buf.writeVarInt(a).writeVarInt(b);
        }

        static Frame read(FriendlyByteBuf buf) {
            return new Frame(buf.readVarInt(), buf.readUtf(32),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()), buf.readVarInt(), buf.readVarInt());
        }
    }

    @SubscribeEvent public static void setup(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Frame.TYPE, StreamCodec.ofMember(Frame::write, Frame::read),
                (frame, context) -> receive.accept(frame));
        registrar.playToServer(Press.TYPE, StreamCodec.unit(new Press()),
                (request, context) -> press((ServerPlayer)context.player()));
    }

    static void request() { PacketDistributor.sendToServer(new Press()); }

    private static void send(ServerPlayer target, Frame frame) {
        if (target.connection != null && target.connection.isAcceptingMessages())
            PacketDistributor.sendToPlayer(target, frame);
    }

    private static void press(ServerPlayer player) {
        if (player != null && player.isAlive() && !player.isSpectator() && !player.isRemoved())
            StarGuard.press(player);
    }

    public static void to(ServerPlayer observer, ServerPlayer owner, String cue, Vec3 origin, Vec3 vector, int a, int b) {
        if (observer.level() == owner.level()) send(observer, new Frame(owner.getId(), cue, origin, vector, a, b));
    }

    public static void self(ServerPlayer owner, String cue, Vec3 origin, Vec3 vector, int a, int b) {
        to(owner, owner, cue, origin, vector, a, b);
    }

    public static void emit(ServerPlayer owner, String cue, Vec3 origin, Vec3 vector, int a, int b) {
        Frame frame = new Frame(owner.getId(), cue, origin, vector, a, b);
        send(owner, frame);
        for (ServerPlayer observer : owner.serverLevel().players()) {
            if (observer != owner && observer.distanceToSqr(owner) <= 96 * 96) send(observer, frame);
        }
    }
}
