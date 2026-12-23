package dev.twf.finalboss.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

/** Snapshot of one castle's permanent kills. Transient lightning and the oath belong to this fight. */
final class KnightSeals {
    private final ApocalypseKnight knight;
    private int broken=-1;
    private boolean spent;
    private int storm;
    private Vec3 target;
    KnightSeals(ApocalypseKnight knight){this.knight=knight;}
    void readCastle(){
        bind(GarrisonSpawns.brokenSeals(knight.world(),BlockPos.containing(knight.center())));
    }
    void bind(int mask){
        broken=mask;spent=false;storm=0;target=null;
        if(!knight.team().isEmpty() && knight.range==null) equip();
    }
    void equip(){
        // Protection XII leaves 52% of the post-armour hit with all seals broken.
        armourPiece(EquipmentSlot.HEAD,Items.NETHERITE_HELMET,intact(1)?3:0);
        armourPiece(EquipmentSlot.CHEST,Items.NETHERITE_CHESTPLATE,12);
        armourPiece(EquipmentSlot.LEGS,Items.NETHERITE_LEGGINGS,intact(2)?3:0);
        armourPiece(EquipmentSlot.FEET,Items.NETHERITE_BOOTS,intact(4)?3:0);
    }
    private void armourPiece(EquipmentSlot slot,Item item,int protection){
        var stack=new ItemStack(item);
        if(protection>0) stack.enchant(knight.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.PROTECTION),protection);
        knight.setItemSlot(slot,stack);
        knight.setDropChance(slot,0);
        // Apply now too, so the opening hit uses the same armour as the next equipment tick.
        stack.forEachModifier(slot,(attribute,modifier)->{
            var instance=knight.getAttribute(attribute);
            if(instance!=null) instance.addOrUpdateTransientModifier(modifier);
        });
    }
    boolean active(){return broken>=0&&knight.range==null;}
    int mask(){return active()?broken:-1;}
    boolean lost(int seal){return active()&&(broken&seal)!=0;}
    boolean intact(int seal){return active()&&(broken&seal)==0;}
    float armour(){return intact(1)?.85f:1f;}
    int thornTicks(){return lost(4)?53:70;}
    int rest(int id){return lost(1)&&(id==4||id==104||id==12||id==6)?20:0;}
    boolean ready(){return mask()==7&&!spent;}
    boolean betray(int id){
        if(id!=18||!ready())return false;
        spent=true;
        return true;
    }
    String banner(){
        if(!active())return "";
        if(broken==7)return "§e封印尽碎";
        return (intact(1)?"§d王铠 ":"")+(intact(2)?"§b苍雷 ":"")+(intact(4)?"§a荆冠":"");
    }
    void landed(int id){
        if(!intact(2)||id!=2&&id!=18&&id!=9||knight.team().isEmpty())return;
        target=knight.clamp(knight.focus().position(),.35);
        storm=26;
        knight.hint("§b苍雷加护 · 离开脚下蓝环");
        knight.sound(target,SoundEvents.TRIDENT_RETURN,1.28f);
    }
    void tick(){
        if(!active())return;
        var fx=knight.fx();
        if(storm>0){
            int t=--storm;
            if(t>0){
                var p=target.add(0,.09,0);
                fx.ring(p,2.2,0x46bcff);
                fx.ring(p,2.2*t/26.,0xd9ffff);
                fx.line(p.add(0,6+.17*t,0),p.add(0,9+.17*t,0),0x62dbff,.15);
            }else{
                Vec3 prev=target;
                for(int i=1;i<=12;i++){
                    var next=target.add(Math.sin(i*12.8)*.7,i*1.36,Math.cos(i*7.94)*.58);
                    fx.line(prev,next,0x86eaff,.28);fx.line(prev,next,0xffffff,.105);prev=next;
                }
                fx.cue(Fx.Cue.SHOCK,target,target.add(2.2,0,0),0x76dfff,9);
                fx.burst(target,0xd6fdff);
                knight.sound(target,SoundEvents.TRIDENT_THUNDER.value(),1.3f);
                for(var p:knight.team())if(knight.siteOf(p)==0&&Math.abs(p.getY()-target.y)<3
                        &&p.position().subtract(target).horizontalDistanceSqr()<=2.2*2.2)
                    knight.hurtPlayer(p,14);
            }
        }
        if(lost(2)){
            Vec3 here=knight.position(),old=new Vec3(knight.xo,knight.yo,knight.zo);
            if(here.distanceToSqr(old)>.38&&here.distanceToSqr(old)<400){
                for(int i:new int[]{-1,1}){
                    Vec3 wing=here.subtract(old).cross(new Vec3(0,1,0)).normalize().scale(i*.64).add(0,1,0);
                    fx.line(old.add(wing),here.add(wing),0x5ce6ff,.132);
                    fx.dot(here.add(wing),.145,0xf3ffff);
                }
            }
        }
    }
}
