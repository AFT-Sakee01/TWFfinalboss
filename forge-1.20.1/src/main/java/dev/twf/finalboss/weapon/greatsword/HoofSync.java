package dev.twf.finalboss.weapon.greatsword;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Cosmetic S2C messages only. No client route, timing or target input is accepted. */
@Mod.EventBusSubscriber(modid = HoofGreatswordItem.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HoofSync {
    enum Kind { START, POINT, SEAL, RIDE, FORK, HIT, BLOCK, FINISH, CLEAR }

    record Frame(UUID owner, ResourceLocation dimension, long tick, Kind kind, int blade, List<Vec3> points) {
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

    private static SimpleChannel channel;
    static Consumer<Frame> onFrame = frame -> {};

    private HoofSync() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            channel = NetworkRegistry.newSimpleChannel(
                    ResourceLocation.fromNamespaceAndPath(HoofGreatswordItem.MOD_ID, "hoof_greatsword"),
                    () -> "2", "2"::equals, "2"::equals);
            channel.messageBuilder(Frame.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                    .encoder(Frame::write).decoder(Frame::read)
                    .consumerMainThread((frame, context) -> onFrame.accept(frame)).add();
        });
    }

    static void send(ServerPlayer player, Kind kind, List<Vec3> points) {
        send(player, kind, -1, points);
    }

    static void send(ServerPlayer player, Kind kind, int blade, List<Vec3> points) {
        channel.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Frame(player.getUUID(), player.level().dimension().location(), player.level().getGameTime(),
                        kind, blade, points));
    }
}
