package dev.twf.finalboss.weapon.crossbow;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Downstream only. One emitter description per release, with sparse corrections for early stops. */
@Mod.EventBusSubscriber(modid = "twffinalboss", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class StormNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.parse("twffinalboss:storm_crossbow"), () -> "1", "1"::equals, "1"::equals);
    static final int RANGE = 64;
    enum Event { FIRE, STOP, PINS, ARM, PULSE, IMPACTS, CLEAR }

    record Signal(UUID id, ResourceLocation dimension, long time, Event event, int flags, List<Vec3> points) {
        Signal {
            points = List.copyOf(points);
            switch (event) {
                case FIRE -> { if (points.size() != 3) throw new IllegalArgumentException("Bolt path"); }
                case STOP -> { if (points.size() != 1) throw new IllegalArgumentException("Bolt stop"); }
                case PINS, ARM, PULSE -> new StormPattern(points, flags);
                case IMPACTS -> {
                    if ((flags >>> StormPattern.MAX_FLIGHTS) != 0 || Integer.bitCount(flags) != points.size())
                        throw new IllegalArgumentException("Feather impacts");
                }
                case CLEAR -> { if (!points.isEmpty()) throw new IllegalArgumentException("Clear"); }
            }
        }

        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeResourceLocation(dimension);
            buf.writeVarLong(time);
            buf.writeEnum(event);
            buf.writeVarInt(flags);
            buf.writeByte(points.size());
            for (Vec3 p : points) buf.writeDouble(p.x).writeDouble(p.y).writeDouble(p.z);
        }

        static Signal decode(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            ResourceLocation dimension = buf.readResourceLocation();
            long time = buf.readVarLong();
            Event event = buf.readEnum(Event.class);
            int flags = buf.readVarInt(), size = buf.readUnsignedByte();
            if (size > StormPattern.MAX_FLIGHTS) throw new IllegalArgumentException("Oversized storm effect");
            List<Vec3> points = new ArrayList<>(size);
            for (int i = 0; i < size; i++) points.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
            return new Signal(id, dimension, time, event, flags, points);
        }
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Signal.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Signal::encode).decoder(Signal::decode)
                .consumerMainThread((signal, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> StormView.receive(signal))).add();
    }

    static void send(ServerLevel level, UUID id, Vec3 at, Event event, int flags, List<Vec3> points) {
        CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(at.x, at.y, at.z,
                RANGE, level.dimension())), new Signal(id, level.dimension().location(), level.getGameTime(),
                event, flags, points));
    }

    private StormNetwork() {}
}
