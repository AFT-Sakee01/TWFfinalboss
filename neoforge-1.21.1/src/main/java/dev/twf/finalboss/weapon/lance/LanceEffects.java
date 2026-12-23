package dev.twf.finalboss.weapon.lance;

import java.util.function.Consumer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Only cast transitions travel over the network. No client hit or trajectory input. */
@EventBusSubscriber(modid = "twffinalboss")
public final class LanceEffects {
    enum Kind { MARK, PIN, IMPACT, REVISE, CLEAR }

    static final int RADIUS = 64;
    static Consumer<Cue> receive = cue -> {};

    private LanceEffects() {}

    record Cue(Kind kind, ResourceLocation dimension, int owner, long placed, Vec3 position, double[] stops) implements CustomPacketPayload {
        static final Type<Cue> TYPE = new Type<>(ResourceLocation.parse("twffinalboss:toll_lance"));
        @Override public Type<Cue> type() { return TYPE; }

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
    public static void setup(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Cue.TYPE, StreamCodec.ofMember(Cue::write, Cue::read),
                (cue, context) -> receive.accept(cue));
    }

    static void send(ServerLevel level, ServerPlayer owner, long placed, Vec3 at, Kind kind, double[] stops) {
        var cue = new Cue(kind, level.dimension().location(), owner.getId(), placed, at, stops.clone());
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, RADIUS, cue);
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
        sound(level, center, SoundEvents.TRIDENT_RIPTIDE_2.value(), .62F, 1.38F);
    }

    static void hit(ServerLevel level, Vec3 contact) {
        level.sendParticles(ParticleTypes.CRIT, contact.x, contact.y, contact.z, 8, .15, .24, .15, .21);
        sound(level, contact, SoundEvents.TRIDENT_HIT, .52F, 1.42F);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }
}
