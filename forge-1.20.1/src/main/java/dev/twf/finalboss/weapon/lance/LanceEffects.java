package dev.twf.finalboss.weapon.lance;

import java.util.function.Consumer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Only cast transitions travel over the network. No client hit or trajectory input. */
@Mod.EventBusSubscriber(modid = "twffinalboss", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LanceEffects {
    enum Kind { MARK, PIN, IMPACT, REVISE, CLEAR }

    static final int RADIUS = 64;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("twffinalboss", "toll_lance"), () -> "1", "1"::equals, "1"::equals);
    static Consumer<Cue> receive = cue -> {};

    private LanceEffects() {}

    record Cue(Kind kind, ResourceLocation dimension, int owner, long placed, Vec3 position, double[] stops) {
        void write(FriendlyByteBuf buf) {
            buf.writeEnum(kind).writeResourceLocation(dimension).writeVarInt(owner).writeLong(placed);
            buf.writeDouble(position.x).writeDouble(position.y).writeDouble(position.z);
            if (kind == Kind.IMPACT || kind == Kind.REVISE) {
                for (double stop : stops) buf.writeFloat((float) stop);
            }
        }

        static Cue read(FriendlyByteBuf buf) {
            Kind kind = buf.readEnum(Kind.class);
            ResourceLocation dimension = buf.readResourceLocation();
            int owner = buf.readVarInt();
            long placed = buf.readLong();
            Vec3 position = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double[] stops = new double[LanceWave.LANES];
            if (kind == Kind.IMPACT || kind == Kind.REVISE) {
                for (int i = 0; i < stops.length; i++) stops[i] = buf.readFloat();
            }
            return new Cue(kind, dimension, owner, placed, position, stops);
        }
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Cue.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Cue::write).decoder(Cue::read)
                .consumerMainThread((cue, context) -> receive.accept(cue)).add();
    }

    static void send(ServerLevel level, ServerPlayer owner, long placed, Vec3 at, Kind kind, double[] stops) {
        var cue = new Cue(kind, level.dimension().location(), owner.getId(), placed, at, stops.clone());
        CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(
                at.x, at.y, at.z, RADIUS, level.dimension())), cue);
    }

    static void place(ServerLevel level, Vec3 center) {
        sound(level, center, SoundEvents.TRIDENT_HIT_GROUND, .8F, .85F);
    }

    static void toll(ServerLevel level, Vec3 center) {
        sound(level, center, SoundEvents.BELL_BLOCK, .68F, 1.65F);
    }

    static void pin(ServerLevel level, ServerPlayer player, Mob mob, long placed) {
        Vec3 eye = player.getEyePosition();
        Vec3 tip = mob.getBoundingBox().inflate(.06).clip(eye, mob.getBoundingBox().getCenter())
                .orElse(mob.getEyePosition());
        send(level, player, placed, tip, Kind.PIN, new double[0]);
        sound(level, tip, SoundEvents.AMETHYST_BLOCK_CHIME, 1, 1.4F);
    }

    static void impact(ServerLevel level, Vec3 center) {
        sound(level, center, SoundEvents.TRIDENT_HIT_GROUND, 1.3F, .55F);
        sound(level, center, SoundEvents.ANVIL_LAND, .72F, .67F);
        sound(level, center, SoundEvents.TRIDENT_RIPTIDE_2, .62F, 1.38F);
    }

    static void hit(ServerLevel level, Vec3 contact) {
        level.sendParticles(ParticleTypes.CRIT, contact.x, contact.y, contact.z, 8, .15, .24, .15, .21);
        sound(level, contact, SoundEvents.TRIDENT_HIT, .52F, 1.42F);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }
}
