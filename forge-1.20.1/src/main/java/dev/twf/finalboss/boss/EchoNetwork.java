package dev.twf.finalboss.boss;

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

/** The shared weapon pose rides the first personal update of each wave, including late joins. */
@Mod.EventBusSubscriber(modid="twffinalboss", bus=Mod.EventBusSubscriber.Bus.MOD)
final class EchoNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("twffinalboss","echo"), () -> "3", "3"::equals, "3"::equals);
    static Consumer<Frame> receive = frame -> {};
    private record PracticeThrow() {}
    record Frame(EchoPattern pattern, int tick, Vec3 rift, boolean safety, EchoFront front, boolean practice) {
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
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Frame.class,0,NetworkDirection.PLAY_TO_CLIENT).encoder(Frame::write)
                .decoder(Frame::read).consumerMainThread((frame,context) -> receive.accept(frame)).add();
        // Vanilla skips empty-hand use in the air. The server knows the cast, target and aim.
        CHANNEL.messageBuilder(PracticeThrow.class,1,NetworkDirection.PLAY_TO_SERVER)
                .encoder((request,buf)->{}).decoder(buf->new PracticeThrow())
                .consumerMainThread((request,context)->EchoCast.practiceThrow(context.get().getSender())).add();
    }

    static void practiceThrow() { CHANNEL.sendToServer(new PracticeThrow()); }

    static void send(ServerPlayer p,Frame frame) {
        if (p.connection!=null && p.connection.connection.isConnected())
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),frame);
    }
}
