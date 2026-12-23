package dev.twf.finalboss.weapon.staff;

import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid = "twffinalboss", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class StaffNetwork {
    private static final String VERSION = "3";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("twffinalboss", "eclipse_staff"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    private record Spark() {}
    record Preview(StaffTrace.Focus focus) {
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
    record Effect(int owner, Style style, StaffBeam beam) {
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
    record Launch(int owner, long fired, StaffBeam.Sight sight) {}
    // One batch only when heads actually stop. A fraction refers to that tick's chord.
    record Stops(int owner, long fired, int elapsed, int hitMask, int stoppedMask,
                 float[] fractions, boolean ended) {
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
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Spark.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> {})
                .decoder(buffer -> new Spark())
                .consumerMainThread((message, context) -> StaffServer.spark(context.get().getSender()))
                .add();
        CHANNEL.messageBuilder(Preview.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Preview::write).decoder(Preview::read)
                .consumerMainThread((message, context) -> onPreview.accept(message.focus))
                .add();
        CHANNEL.messageBuilder(Effect.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Effect::write).decoder(Effect::read)
                .consumerMainThread((message, context) -> onEffect.accept(message))
                .add();
        CHANNEL.messageBuilder(Launch.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((message, buffer) -> {
                    buffer.writeVarInt(message.owner).writeLong(message.fired);
                    writeSight(buffer, message.sight);
                })
                .decoder(buffer -> new Launch(buffer.readVarInt(), buffer.readLong(), readSight(buffer)))
                .consumerMainThread((message, context) -> onLaunch.accept(message))
                .add();
        CHANNEL.messageBuilder(Stops.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Stops::write).decoder(Stops::read)
                .consumerMainThread((message, context) -> onStops.accept(message))
                .add();
    }

    static void requestSpark() {
        CHANNEL.sendToServer(new Spark());
    }

    static void preview(ServerPlayer player, StaffTrace.Focus focus) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Preview(focus));
    }

    static void effect(ServerPlayer player, Style style, StaffBeam beam) {
        near(player.level().dimension(), beam.from(), new Effect(player.getId(), style, beam));
    }

    static void near(ResourceKey<Level> dimension, Vec3 p, Object message) {
        CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                p.x, p.y, p.z, 48, dimension)), message);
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
