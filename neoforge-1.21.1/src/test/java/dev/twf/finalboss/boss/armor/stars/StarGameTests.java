package dev.twf.finalboss.boss.armor.stars;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.ArmorGear;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class StarGameTests {
    @GameTest(template="arena",batch="armor_stars")
    public static void actualArrowBlockedAndClear(GameTestHelper h) {
        var level=h.getLevel();
        var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"StarArrow")) {
            @Override public boolean isCreative() { return false; }
        };
        Vec3 center=h.absoluteVec(new Vec3(10.5,74,10.5));
        p.setPos(center);
        p.setYRot(0);
        for(var slot:new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.LEGS})
            p.setItemSlot(slot,new ItemStack(ArmorGear.item(slot)));
        var archer=EntityType.SKELETON.create(level);
        archer.setPos(center.add(0,0,-7));
        var wall=BlockPos.containing(center.add(0,1,-2));
        var old=level.getBlockState(wall);
        Arrow shot=EntityType.ARROW.create(level);
        shot.setOwner(archer);
        shot.setNoGravity(true);
        shot.setPos(center.add(0,1.25,-5));
        shot.setDeltaMovement(0,0,1);
        level.addFreshEntity(shot);
        try {
            var watch=StarCatch.watch(p,archer);
            int[] cues={0};
            StarWarning.Sink sink=(point,v,eta,life)->{ if(life>0) cues[0]++; };
            level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            VanillaShots.sample(watch);
            watch.warning.flush(0,true,sink);
            h.assertTrue(cues[0]==0,"warning behind wall");
            level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
            VanillaShots.sample(watch);
            watch.warning.flush(1,true,sink);
            h.assertTrue(cues[0]==1,"no warning for incoming arrow");
            h.assertTrue(StarCatch.isProjectile(p,level.damageSources().arrow(shot,archer)),"hostile arrow rejected");
            h.assertTrue(!StarCatch.isProjectile(p,level.damageSources().arrow(shot,p)),"own arrow accepted");
            shot.setPos(center.add(.94,1.25,-1.9));
            for(int n=0;n<5;n++) {
                // ServerLevel normally snapshots and increments before invoking Entity.tick.
                shot.setOldPosAndRot();
                shot.tickCount++;
                shot.tick();
                StarCatch.end(p);
                if(n<2) h.assertTrue(StarCatch.count(p)==0,"awarded before exit");
            }
            h.assertTrue(StarCatch.count(p)==1,"missing graze on real arrow exit");
        } finally {
            StarCatch.remove(p);
            shot.discard();
            archer.discard();
            level.setBlockAndUpdate(wall,old);
        }
        h.succeed();
    }
}
