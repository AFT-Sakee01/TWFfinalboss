package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

/** One shared, already filled chest. Opening it never makes a second roll. */
final class KnightLoot {
    private static final ResourceLocation TABLE=ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"chests/apocalypse_knight");
    private static final ResourceLocation OAK=ResourceLocation.fromNamespaceAndPath("twilightforest","twilight_oak_chest");
    private static final ResourceLocation APPEAR=ResourceLocation.fromNamespaceAndPath("twilightforest","block.twilightforest.boss_chest.appear");
    private static final String MARKER="twffinalboss:knight_loot";

    static boolean isReward(ServerLevel level,BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getPersistentData().getBoolean(MARKER);
    }

    static void place(TowerArena arena,List<ServerPlayer> survivors) {
        if(survivors.isEmpty() || arena.lootChest!=null) return;
        var level=arena.level;
        var table=level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, TABLE));
        BlockPos target=arena.lootOrigin();
        Container chest=null;
        int slot=0;
        for(var player:survivors) {
            var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(target))
                    .withParameter(LootContextParams.THIS_ENTITY,player).withLuck(player.getLuck())
                    .create(LootContextParamSets.CHEST);
            for(var stack:table.getRandomItems(params)) {
                if(chest==null || slot>=chest.getContainerSize()) {
                    chest=create(arena,target);
                    slot=0;
                }
                // Never replace someone's construction to fit a container.
                if(chest==null) player.getInventory().placeItemBackInInventory(stack);
                else chest.setItem(slot++,stack);
            }
        }
    }

    private static Container create(TowerArena arena,BlockPos origin) {
        var level=arena.level;
        var block=BuiltInRegistries.BLOCK.get(OAK);
        if(!(block instanceof ChestBlock)) block=Blocks.CHEST;
        var state=block.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);
        BlockPos free=null;
        for(var pos:BlockPos.spiralAround(origin,5,Direction.EAST,Direction.SOUTH)) {
            // Keep repeat wins on the strip between the closed wall and the south relay.
            if(arena.natural && Math.abs(pos.getZ()-origin.getZ())>2) continue;
            if(!arena.natural && pos.equals(origin)) continue;
            if(!level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)
                    || level.isOutsideBuildHeight(pos.above()) || !level.isEmptyBlock(pos)
                    || !level.isEmptyBlock(pos.above())) continue;
            if(free==null) free=pos.immutable();
            var floor=level.getBlockState(pos.below());
            if(floor.isFaceSturdy(level,pos.below(),Direction.UP) && !floor.is(KnightRegistry.FLOOR.get())) {
                free=pos.immutable();
                break;
            }
        }
        if(free==null || !level.setBlockAndUpdate(free,state)) return null;
        if(!(level.getBlockEntity(free) instanceof ChestBlockEntity chest)) {
            level.removeBlock(free,false);
            return null;
        }
        chest.getPersistentData().putBoolean(MARKER,true);
        chest.applyComponents(chest.collectComponents(),DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME,Component.translatable("itemGroup.twffinalboss.relics")).build());
        chest.setChanged();
        if(arena.lootChest==null) arena.lootChest=free;
        var sound=BuiltInRegistries.SOUND_EVENT.get(APPEAR);
        level.playSound(null,free,sound==null?SoundEvents.CHEST_OPEN:sound,SoundSource.BLOCKS,1,1);
        return chest;
    }
}
