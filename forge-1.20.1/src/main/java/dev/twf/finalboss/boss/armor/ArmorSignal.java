package dev.twf.finalboss.boss.armor;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.guard.StarGuard;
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

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ArmorSignal {
    private ArmorSignal() {}
    static Consumer<Frame> receive = frame -> {};
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, "armor"), () -> "1", "1"::equals, "1"::equals);
    private record Press() {}

    record Frame(int id, String cue, Vec3 origin, Vec3 vector, int a, int b) {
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

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Frame.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Frame::write).decoder(Frame::read)
                .consumerMainThread((frame, context) -> receive.accept(frame)).add();
        CHANNEL.messageBuilder(Press.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((request, buf) -> {}).decoder(buf -> new Press())
                .consumerMainThread((request, context) -> press(context.get().getSender())).add();
    }

    static void request() { CHANNEL.sendToServer(new Press()); }

    private static void send(ServerPlayer target, Frame frame) {
        if (target.connection != null && target.connection.connection.isConnected())
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), frame);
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
