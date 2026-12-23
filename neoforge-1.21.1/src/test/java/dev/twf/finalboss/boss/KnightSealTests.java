package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class KnightSealTests {
    static final class Pilot extends FakePlayer {
        float damage;
        Pilot(GameTestHelper h,String name){super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));}
        @Override public boolean hurt(DamageSource src,float n){damage+=n;return true;}
    }
    static final class Stage implements AutoCloseable {
        final Pilot p;
        final ApocalypseKnight k;
        Stage(GameTestHelper h,int bits){
            var center=h.absoluteVec(new Vec3(12.5,1,12.5));
            p=new Pilot(h,"SealPilot");p.setPos(center);
            k=KnightRegistry.KNIGHT.get().create(h.getLevel());
            k.prepare(new TowerArena(h.getLevel(),center,10,false),0);
            h.assertTrue(k.seals.mask()==-1,"Practice inherited a seal");
            k.seals.bind(bits);
            h.assertTrue(k.join(p),"Could not join");
            k.countdown=0;
        }
        void tick(){k.tickCount++;k.tick();}
        @Override public void close(){k.discard();Fx.take(p);}
    }
    @GameTest(template="arena",batch="knight_seals")
    public static void independentBenefits(GameTestHelper h){
        for(int mask=0;mask<8;mask++)try(var s=new Stage(h,mask)){
            var k=s.k;
            h.assertTrue(k.getArmorValue()==20 && k.getAttributeValue(Attributes.ARMOR_TOUGHNESS)==12,"Netherite stats");
            checkProtection(h,k,EquipmentSlot.HEAD,(mask&1)==0?3:0);
            checkProtection(h,k,EquipmentSlot.CHEST,12);
            checkProtection(h,k,EquipmentSlot.LEGS,(mask&2)==0?3:0);
            checkProtection(h,k,EquipmentSlot.FEET,(mask&4)==0?3:0);
            float hp=k.getHealth();
            h.assertTrue(k.hurt(s.p.damageSources().playerAttack(s.p),20),"Incoming player damage rejected");
            float raw=(mask&1)==0?17:20;
            int protection=12+3*(3-Integer.bitCount(mask));
            float actual=CombatRules.getDamageAfterMagicAbsorb(CombatRules.getDamageAfterAbsorb(k,raw,
                    s.p.damageSources().playerAttack(s.p),20,12),protection);
            h.assertTrue(Math.abs(hp-k.getHealth()-actual)<.002,"Armour "+mask+" lost "+(hp-k.getHealth()));
            h.assertTrue(k.seals.rest(4)==((mask&1)==0?0:20)&&k.seals.rest(18)==0,"Heavy rest "+mask);
            h.assertTrue(k.seals.thornTicks()==((mask&4)==0?70:53),"Thorn duration "+mask);
            k.seals.landed(2);
            for(int i=0;i<25;i++)k.seals.tick();
            h.assertTrue(s.p.damage==0,"Lightning came early");
            k.seals.tick();
            h.assertTrue(s.p.damage==((mask&2)==0?EncounterTests.expectedDamage(14):0),"Lightning "+mask);
            float damage=s.p.damage;
            k.seals.landed(2);s.p.setPos(k.center().add(3,0,0));
            for(int i=0;i<30;i++)k.seals.tick();
            h.assertTrue(s.p.damage==damage,"Delayed strike chased player after lock");
            h.assertTrue(k.seals.ready()==(mask==7),"Wrong revolt eligibility "+mask);
        }
        LogUtils.getLogger().info("Seal effects passed: 8 masks, netherite, Protection, 15% armour, delayed bolt, thorns, recovery");
        h.succeed();
    }
    private static void checkProtection(GameTestHelper h,ApocalypseKnight k,EquipmentSlot slot,int expected){
        var piece=k.getItemBySlot(slot);
        var enchantment=k.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        h.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(enchantment,piece)==expected,
                "Protection on "+slot+" should be "+expected);
    }
    @GameTest(template="arena",batch="knight_seals")
    public static void earlyBrambleRelease(GameTestHelper h){
        for(int mask:new int[]{0,4})try(var s=new Stage(h,mask)){
            var k=s.k;k.cast=new PatternCast(k,16);
            int n=mask==0?70:53;
            for(int i=1;i<n;i++)s.tick();
            h.assertTrue(k.cast!=null&&s.p.damage==0,"Premature release");
            s.tick();h.assertTrue(k.cast==null&&s.p.damage==EncounterTests.expectedDamage(28),"Active thorn window leaked");
        }
        h.succeed();
    }
    @GameTest(template="arena",batch="knight_seals")
    public static void onlyFirstRideTurns(GameTestHelper h){
        for(int count:new int[]{1,2})try(var s=new Stage(h,7)){
            var k=s.k;
            if(count==2){
                var ally=new Pilot(h,"SealAlly");ally.setPos(k.center().add(0,0,2));
                k.countdown=5;h.assertTrue(k.join(ally),"Second fighter missing");k.countdown=0;
            }
            k.rotation.enter(3);k.setHealth(k.getMaxHealth()*Rotation.threshold(2));
            s.tick();
            h.assertTrue(k.cast instanceof OathCast&&!k.seals.ready(),"Did not reserve first ride");
            var frame=Fx.take(s.p);
            h.assertTrue(frame.shapes().stream().filter(x->x.kind()==Fx.Kind.OATH).count()==3,"Lost a rider");
            for(int t=1;t<OathCast.IMPACT;t++)s.tick();
            h.assertTrue(k.fallAge(k.tickCount)<0&&!k.broken(),"Rider fell early");
            s.tick();
            h.assertTrue(k.fallAge(k.tickCount)>=0,"No dismount");
            for(int i=0;i<OathCast.FALL;i++)s.tick();
            h.assertTrue(k.cast==null&&k.broken()&&k.recovery==120&&s.p.damage==0,"Impact left hostile hits or wrong exposure");
            float hp=k.getHealth();
            h.assertTrue(k.hurt(s.p.damageSources().playerAttack(s.p),10)&&Math.abs(hp-k.getHealth()-EncounterTests.armoured(k,15))<.002,"No 1.5x window");
            for(int i=0;i<119;i++)s.tick();
            h.assertTrue(k.broken()&&k.recovery==1,"Short exposure");
            s.tick();
            h.assertTrue(!k.broken()&&k.recovery==0&&k.fallAge(k.tickCount)<0,"Long exposure");
            h.assertTrue(k.rotation.peek()==107&&!k.seals.betray(18),"Rotation repeated oath");
            s.tick();
            h.assertTrue(k.cast instanceof KnightRush && k.cast.id==19 && !k.flying(),"Remount skipped the grounded attack");
            for(int i=0;i<KnightRush.END;i++) s.tick();
            h.assertTrue(k.cast==null && k.rotation.peek()==107,"Grounded attack consumed a ride");
            // Refill this phase without resetting encounter state. Its next ride must be ordinary.
            k.rotation.enter(3);
            for(int i=0;i<60&&k.cast==null;i++)s.tick();
            h.assertTrue(k.cast instanceof PatternCast&&k.cast.id==18,"Second ride replaced twice");
        }
        LogUtils.getLogger().info("Oath passed: first ride only, solo and duo, 3 mounts, fall, 120 ticks at 1.5x and normal remount");
        h.succeed();
    }
    @GameTest(template="arena",batch="knight_seals")
    public static void unbrokenReward(GameTestHelper h){
        var p=new Pilot(h,"CrownPilot");
        var crown=KnightRegistry.CROWN.get();
        for(String id:List.of("break_chains","lonely_king","defy_fate")){
            h.assertTrue(h.getLevel().getServer().getAdvancements().get(
                    ResourceLocation.fromNamespaceAndPath("twffinalboss","seals/"+id))!=null,"Missing advancement "+id);
        }
        for(int i=-1;i<8;i++)if(i!=0)SealRewards.victory(i,List.of(p));
        h.assertTrue(p.getInventory().countItem(crown)==0,"Crown awarded outside challenge");
        SealRewards.victory(0,List.of(p));
        h.assertTrue(p.getInventory().countItem(crown)==1&&p.getEquipmentSlotForItem(new ItemStack(crown))==EquipmentSlot.HEAD,
                "Missing wearable crown");
        h.succeed();
    }
}
