package dev.twf.finalboss.weapon.greatsword;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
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

/** Cosmetic S2C messages only. No client route, timing or target input is accepted. */
@EventBusSubscriber(modid = HoofGreatswordItem.MOD_ID)
public final class HoofSync {
    enum Kind { START, POINT, SEAL, RIDE, FORK, HIT, BLOCK, FINISH, CLEAR }

    record Frame(UUID owner, ResourceLocation dimension, long tick, Kind kind, int blade, List<Vec3> points) implements CustomPacketPayload {
        static final Type<Frame> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:hoof_greatsword"));
        @Override public Type<Frame> type() { return TYPE; }

        void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(owner);
            buffer.writeResourceLocation(dimension);
            buffer.writeVarLong(tick);
            buffer.writeEnum(kind);
            buffer.writeByte(blade);
            buffer.writeCollection(points, (buf, p) -> buf.writeDouble(p.x).writeDouble(p.y).writeDouble(p.z));
        }

        static Frame read(FriendlyByteBuf buffer) {
            UUID owner = buffer.readUUID();
            ResourceLocation dimension = buffer.readResourceLocation();
            long tick = buffer.readVarLong();
            Kind kind = buffer.readEnum(Kind.class);
            int blade = buffer.readByte();
            List<Vec3> points = buffer.readCollection(
                    FriendlyByteBuf.limitValue(ArrayList::new, HoofRun.RECORD_TICKS + 4),
                    buf -> new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
            return new Frame(owner, dimension, tick, kind, blade, points);
        }
    }

    static Consumer<Frame> onFrame = frame -> {};

    private HoofSync() {}

    @SubscribeEvent
    public static void setup(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Frame.TYPE, StreamCodec.ofMember(Frame::write, Frame::read),
                (frame, context) -> onFrame.accept(frame));
    }

    static void send(ServerPlayer player, Kind kind, List<Vec3> points) {
        send(player, kind, -1, points);
    }

    static void send(ServerPlayer player, Kind kind, int blade, List<Vec3> points) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                new Frame(player.getUUID(), player.level().dimension().location(), player.level().getGameTime(),
                        kind, blade, points));
    }
}
