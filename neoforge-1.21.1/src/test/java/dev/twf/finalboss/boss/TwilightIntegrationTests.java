package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class TwilightIntegrationTests {
    private static final class Observer extends FakePlayer {
        int hits;
        Observer(ServerLevel level,String name,Vec3 feet) {
            super(level,new GameProfile(UUID.randomUUID(),name));
            setPos(feet);
            setOnGround(true);
        }
        @Override public boolean hurt(DamageSource src,float damage) { hits++; return true; }
    }
    @GameTest(template="arena",batch="twilight_dimension")
    public static void distantInterrupt(GameTestHelper h) {
        if (!ModList.get().isLoaded("twilightforest")) { h.succeed(); return; }
        var level=h.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("twilightforest","twilight_forest")));
        h.assertTrue(level!=null,"Missing Twilight dimension");
        // A late observer enters just after the first source is frozen. Only the near player is in the party.
        BlockPos a=new BlockPos(8,level.getMaxBuildHeight()-36,8);
        BlockPos b=a.offset(80,0,0);
        List<BlockPos> floors=new ArrayList<>();
        var near=new Observer(level,"NearObserver",Vec3.atBottomCenterOf(a.above()));
        var far=new Observer(level,"FarObserver",Vec3.atBottomCenterOf(b.above()));
        var late=new Observer(level,"LateObserver",far.position().add(2,0,0));
        var knight=KnightRegistry.KNIGHT.get().create(level);
        try {
            for (BlockPos centre:List.of(a,b)) {
                level.getChunkAt(centre);
                for (int x=-5;x<=5;x++) for (int z=-5;z<=5;z++) {
                    BlockPos pos=centre.offset(x,0,z);
                    if (TowerFloor.place(level,pos)) floors.add(pos);
                }
            }
            level.addNewPlayer(near);
            level.addNewPlayer(far);
            knight.prepare(new TowerArena(level,near.position(),10,false),200);
            knight.join(near);
            knight.countdown=0;
            for (int tick=0;tick<15;tick++) knight.tick();
            level.addNewPlayer(late);
            for (int tick=15;tick<63;tick++) knight.tick();
            h.assertTrue(late.hits==0,"Late observer was struck without an opening lock");
            h.assertTrue(near.hits==1 && far.hits==1 && knight.team().size()==1,"Incorrect scope "+near.hits+"/"+far.hits);
            var item=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("twilightforest","naga_trophy"));
            far.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
            far.setXRot(-11);
            h.assertTrue(EchoCast.attempt(far,InteractionHand.MAIN_HAND) && far.getMainHandItem().isEmpty(),"Far throw was not charged");
            for (int t=0;t<60;t++) knight.tick();
            h.assertTrue(knight.broken() && near.hits==1 && far.hits==1,"Far throw did not prevent the second wave");
        } finally {
            knight.discard();
            level.removePlayerImmediately(near,Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(far,Entity.RemovalReason.DISCARDED);
            if (level.players().contains(late)) level.removePlayerImmediately(late,Entity.RemovalReason.DISCARDED);
            for (var floor:floors) TowerFloor.release(level,floor);
        }
        h.succeed();
    }
}
