package dev.twf.finalboss.weapon.shield;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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

/** Nearby observers get shield keyframes, one whole fan at release and sparse contact reports. */
@Mod.EventBusSubscriber(modid = "twffinalboss", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BucklerNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("twffinalboss", "mirror_buckler"), () -> "2", "2"::equals, "2"::equals);

    enum Action { FLY, CATCH, PERFECT, CLEAR }

    record Frame(int owner, ResourceLocation dimension, Vec3 position, Vec3 motion, int hand,
                 int remaining, int cooldown, Action action) {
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

    record Contacts(int owner, ResourceLocation dimension, boolean fan, List<MoonFan.Stop> stops, List<Vec3> hits) {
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
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Frame.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Frame::encode).decoder(Frame::decode)
                .consumerMainThread((frame, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> BucklerClient.receive(frame)))
                .add();
        CHANNEL.messageBuilder(Contacts.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Contacts::encode).decoder(Contacts::decode)
                .consumerMainThread((report, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> BucklerClient.receive(report)))
                .add();
    }

    private static PacketDistributor.PacketTarget nearby(ServerPlayer owner) {
        return PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                owner.getX(), owner.getY(), owner.getZ(), 52, owner.level().dimension()));
    }

    static void send(ServerPlayer owner, Vec3 at, Vec3 motion, int hand, int remaining, int cooldown, Action action) {
        CHANNEL.send(nearby(owner), new Frame(owner.getId(), owner.level().dimension().location(),
                at, motion, hand, remaining, cooldown, action));
    }

    static void contacts(ServerPlayer owner, boolean fan, List<MoonFan.Stop> stops, List<Vec3> hits) {
        if (!stops.isEmpty() || !hits.isEmpty()) {
            CHANNEL.send(nearby(owner), new Contacts(owner.getId(), owner.level().dimension().location(), fan, stops, hits));
        }
    }
}
