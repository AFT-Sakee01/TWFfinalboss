package dev.twf.finalboss.weapon.staff;

import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

@EventBusSubscriber(modid = "twffinalboss")
public final class StaffNetwork {

    private record Spark() implements CustomPacketPayload {
        static final Type<Spark> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:eclipse_staff_spark"));
        @Override public Type<Spark> type() { return TYPE; }
    }
    record Preview(StaffTrace.Focus focus) implements CustomPacketPayload {
        static final Type<Preview> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:eclipse_staff_preview"));
        @Override public Type<Preview> type() { return TYPE; }

        void write(FriendlyByteBuf buffer) {
            buffer.writeNullable(focus, (b, f) -> {
                writePoint(b, f.anchor());
                writePoint(b, f.point());
                b.writeBoolean(f.valid());
            });
        }

        static Preview read(FriendlyByteBuf buffer) {
            return new Preview(buffer.readNullable(b -> new StaffTrace.Focus(
                    readPoint(b), readPoint(b), b.readBoolean())));
        }
    }
    enum Style { STAR, ORBIT, RECALL, DISMISS }
    record Effect(int owner, Style style, StaffBeam beam) implements CustomPacketPayload {
        static final Type<Effect> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:eclipse_staff_effect"));
        @Override public Type<Effect> type() { return TYPE; }

        void write(FriendlyByteBuf buffer) {
            buffer.writeVarInt(owner).writeEnum(style);
            if (style == Style.STAR) writeBeam(buffer, beam);
            else writePoint(buffer, beam.from());
        }

        static Effect read(FriendlyByteBuf buffer) {
            int owner = buffer.readVarInt();
            Style style = buffer.readEnum(Style.class);
            if (style == Style.STAR) return new Effect(owner, style, readBeam(buffer));
            Vec3 point = readPoint(buffer);
            return new Effect(owner, style, new StaffBeam(point, point, false));
        }
    }
    record Launch(int owner, long fired, StaffBeam.Sight sight) implements CustomPacketPayload {
        static final Type<Launch> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:eclipse_staff_launch"));
        @Override public Type<Launch> type() { return TYPE; }

        void write(FriendlyByteBuf buffer) {
            buffer.writeVarInt(owner).writeLong(fired);
            writeSight(buffer, sight);
        }

        static Launch read(FriendlyByteBuf buffer) {
            return new Launch(buffer.readVarInt(), buffer.readLong(), readSight(buffer));
        }
    }
    // One batch only when heads actually stop. A fraction refers to that tick's chord.
    record Stops(int owner, long fired, int elapsed, int hitMask, int stoppedMask,
                 float[] fractions, boolean ended) implements CustomPacketPayload {
        static final Type<Stops> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:eclipse_staff_stops"));
        @Override public Type<Stops> type() { return TYPE; }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(owner).writeLong(fired).writeByte(elapsed).writeShort(hitMask)
                    .writeShort(stoppedMask).writeBoolean(ended);
            for (int i = 0; i < EclipseBloom.COUNT; i++) {
                if ((stoppedMask & (1 << i)) != 0) buf.writeFloat(fractions[i]);
            }
        }

        static Stops read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            long time = buf.readLong();
            int age = buf.readUnsignedByte(), hit = buf.readUnsignedShort(), mask = buf.readUnsignedShort();
            boolean end = buf.readBoolean();
            float[] fractions = new float[EclipseBloom.COUNT];
            for (int i = 0; i < fractions.length; i++) {
                if ((mask & (1 << i)) != 0) fractions[i] = buf.readFloat();
            }
            return new Stops(id, time, age, hit, mask, fractions, end);
        }
    }

    // Installed on the physical client only. No client classes in common event signatures.
    static Consumer<StaffTrace.Focus> onPreview;
    static Consumer<Effect> onEffect;
    static Consumer<Launch> onLaunch;
    static Consumer<Stops> onStops;

    private StaffNetwork() {}

    @SubscribeEvent
    public static void setup(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Spark.TYPE, StreamCodec.unit(new Spark()),
                (message, context) -> StaffServer.spark((ServerPlayer) context.player()));
        registrar.playToClient(Preview.TYPE, StreamCodec.ofMember(Preview::write, Preview::read),
                (message, context) -> onPreview.accept(message.focus));
        registrar.playToClient(Effect.TYPE, StreamCodec.ofMember(Effect::write, Effect::read),
                (message, context) -> onEffect.accept(message));
        registrar.playToClient(Launch.TYPE, StreamCodec.ofMember(Launch::write, Launch::read),
                (message, context) -> onLaunch.accept(message));
        registrar.playToClient(Stops.TYPE, StreamCodec.ofMember(Stops::write, Stops::read),
                (message, context) -> onStops.accept(message));
    }

    static void requestSpark() {
        PacketDistributor.sendToServer(new Spark());
    }

    static void preview(ServerPlayer player, StaffTrace.Focus focus) {
        PacketDistributor.sendToPlayer(player, new Preview(focus));
    }

    static void effect(ServerPlayer player, Style style, StaffBeam beam) {
        near(player.level().dimension(), beam.from(), new Effect(player.getId(), style, beam));
    }

    static void near(ResourceKey<Level> dimension, Vec3 p, CustomPacketPayload message) {
        // Dismissals after a dimension change still go to observers in the original level.
        var server = ServerLifecycleHooks.getCurrentServer();
        var level = server == null ? null : server.getLevel(dimension);
        if (level != null) PacketDistributor.sendToPlayersNear(level, null, p.x, p.y, p.z, 48, message);
    }

    static void effect(ServerPlayer player, Style style, Vec3 point) {
        effect(player, style, new StaffBeam(point, point, false));
    }

    private static void writePoint(FriendlyByteBuf buffer, Vec3 point) {
        buffer.writeDouble(point.x).writeDouble(point.y).writeDouble(point.z);
    }

    private static Vec3 readPoint(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    private static void writeBeam(FriendlyByteBuf buffer, StaffBeam beam) {
        writePoint(buffer, beam.from());
        writePoint(buffer, beam.to());
        buffer.writeBoolean(beam.blocked());
    }

    private static StaffBeam readBeam(FriendlyByteBuf buffer) {
        return new StaffBeam(readPoint(buffer), readPoint(buffer), buffer.readBoolean());
    }

    private static void writeSight(FriendlyByteBuf buffer, StaffBeam.Sight sight) {
        writeBeam(buffer, sight.sun());
        writeBeam(buffer, sight.moon());
        writePoint(buffer, sight.focus());
        buffer.writeBoolean(sight.valid());
    }

    private static StaffBeam.Sight readSight(FriendlyByteBuf buffer) {
        return new StaffBeam.Sight(readBeam(buffer), readBeam(buffer), readPoint(buffer), buffer.readBoolean());
    }
}
