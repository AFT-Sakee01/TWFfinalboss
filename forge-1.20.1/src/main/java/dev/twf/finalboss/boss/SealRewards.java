package dev.twf.finalboss.boss;

import java.util.List;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

final class SealRewards {
    private SealRewards() {}
    static final class Crown extends Item implements Equipable {
        Crown(){super(new Item.Properties().rarity(Rarity.EPIC).stacksTo(1).fireResistant());}
        @Override public EquipmentSlot getEquipmentSlot(){return EquipmentSlot.HEAD;}
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
            return swapWithEquipmentSlot(this,level,player,hand);
        }
    }
    private static void award(ServerPlayer player,String name){
        var id=ResourceLocation.fromNamespaceAndPath("twffinalboss","seals/"+name);
        var advancement=player.serverLevel().getServer().getAdvancements().getAdvancement(id);
        if(advancement!=null&&player.getAdvancements()!=null)player.getAdvancements().award(advancement,"done");
    }
    static void broken(GarrisonMob mob){
        int bit=mob.kind().seal();
        if(bit==0||mob.castle()==null||!(mob.level() instanceof ServerLevel level))return;
        int mask=GarrisonSpawns.brokenSeals(level,mob.castle());
        String loss=switch(bit){case 1->"§d不破王铠已碎";case 2->"§b苍雷加护已散";default->"§a不朽荆冠已枯";};
        var dust=new DustParticleOptions(new Vector3f(bit==1?1:.32f,bit==4?1:.57f,bit==4?.32f:1),1.6f);
        level.sendParticles(dust,mob.getX(),mob.getY()+1.2,mob.getZ(),78,.87,.94,.87,.02);
        mob.sound(SoundEvents.BEACON_DEACTIVATE,1.4f);
        for(var p:level.players())if(mob.distanceToSqr(p)<32*32&&!p.isSpectator()&&!p.isCreative()){
            p.sendSystemMessage(Component.literal(loss+"  §f·  已破封印 "+Integer.bitCount(mask)+"/3"+
                    (mask==7?"  §6远处传来三声马嘶。":"")));
            award(p,"break_chains");
        }
    }
    static void victory(int mask,List<ServerPlayer> survivors){
        dev.twf.finalboss.boss.armor.smith.ArmorSmithing.victory(survivors);
        if(mask!=0&&mask!=7)return;
        for(var p:survivors){
            if(p.isCreative()||p.isSpectator()||!p.isAlive())continue;
            if(mask==7)award(p,"lonely_king");
            else {
                award(p,"defy_fate");
                ItemStack crown=new ItemStack(KnightRegistry.CROWN.get());
                if(!p.addItem(crown)){
                    var drop=p.drop(crown,false);
                    if(drop!=null)drop.setTarget(p.getUUID());
                }
                p.sendSystemMessage(Component.literal("§6逆天而行  §f·  获得天启王冠，可佩戴在头部"));
            }
        }
    }
}
