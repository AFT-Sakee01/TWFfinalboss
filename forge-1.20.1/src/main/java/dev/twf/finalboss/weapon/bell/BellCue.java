package dev.twf.finalboss.weapon.bell;

import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** One-way visual events only. A single launch reconstructs all six curves. */
@Mod.EventBusSubscriber(modid = "twffinalboss", bus = Mod.EventBusSubscriber.Bus.MOD)
public record BellCue(Phase phase, UUID owner, Vec3 position, int data, long start, ResourceLocation dimension) {
    enum Phase { CALL, MARK, LOCK, WAVE, CONTACT, STOP }

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("twffinalboss", "four_riders_bell"), () -> "2", "2"::equals, "2"::equals);

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(BellCue.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BellCue::write).decoder(BellCue::read)
                .consumerMainThread((cue, context) -> { BellClient.show(cue); }).add();
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeEnum(phase);
        buf.writeUUID(owner);
        buf.writeDouble(position.x).writeDouble(position.y).writeDouble(position.z);
        buf.writeVarInt(data);
        buf.writeVarLong(start);
        buf.writeResourceLocation(dimension);
    }

    private static BellCue read(FriendlyByteBuf buf) {
        return new BellCue(buf.readEnum(Phase.class), buf.readUUID(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readVarInt(),
                buf.readVarLong(), buf.readResourceLocation());
    }

    private static void send(ServerLevel level, Phase phase, UUID owner, Vec3 position, int data, long start) {
        var cue = new BellCue(phase, owner, position, data, start, level.dimension().location());
        CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(
                position.x, position.y, position.z, 64, level.dimension())), cue);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    static void call(ServerLevel level, BellSequence.Call call) {
        send(level, Phase.CALL, call.owner, call.origin, 0, call.start);
        sound(level, call.origin, SoundEvents.CHAIN_PLACE, 1.1F, 0.8F);
    }

    static void hoof(ServerLevel level, Vec3 pos, int rider) {
        sound(level, pos, SoundEvents.HORSE_STEP_WOOD, 1.6F, 0.78F + rider * 0.15F);
        level.sendParticles(ParticleTypes.WAX_ON, pos.x, pos.y + 0.25, pos.z, 5, 0.45, 0.15, 0.45, 0.16);
    }

    static void mark(ServerLevel level, UUID owner, LivingEntity target) {
        send(level, Phase.MARK, owner, target.position(), target.getId(), level.getGameTime());
        sound(level, target.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F, 1.4F);
    }

    static void lock(ServerLevel level, UUID owner, Vec3 pos) {
        send(level, Phase.LOCK, owner, pos, 0, level.getGameTime());
        sound(level, pos, SoundEvents.CHAIN_HIT, 1.5F, 1.35F);
        sound(level, pos, SoundEvents.BELL_BLOCK, 1.6F, 0.8F);
    }

    static void land(ServerLevel level, BellStar wave) {
        Vec3 pos = wave.origin;
        send(level, Phase.WAVE, wave.owner, pos, 0, wave.start);
        sound(level, pos, SoundEvents.TRIDENT_HIT_GROUND, 1.6F, 0.65F);
        sound(level, pos, SoundEvents.TRIDENT_RIPTIDE_2, 0.72F, 1.25F);
        sound(level, pos, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2F, 0.7F);
        level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 0.15, pos.z, 9, 0.65, 0.12, 0.65, 0.14);
    }

    // One combined event only on a hit or a wall. Both masks use the same lane numbering.
    static void contact(ServerLevel level, BellStar wave, int age, int events) {
        int data = (age << (BellStar.ARMS * 2)) | events;
        send(level, Phase.CONTACT, wave.owner, wave.origin, data, wave.start);
    }

    static void stop(ServerLevel level, UUID owner, Vec3 pos) {
        send(level, Phase.STOP, owner, pos, 0, level.getGameTime());
    }
}
