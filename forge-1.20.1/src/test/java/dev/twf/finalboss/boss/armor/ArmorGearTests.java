package dev.twf.finalboss.boss.armor;

import dev.twf.finalboss.TwfFinalBoss;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class ArmorGearTests {
    @GameTest(template="arena", batch="armor_gear")
    public static void finalTollEquipment(GameTestHelper h) {
        var wearer = h.spawn(EntityType.HUSK, 4, 2, 4);
        wearer.setNoAi(true);
        double base = wearer.getAttributeValue(Attributes.ARMOR);
        var slots = new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        var durability = new int[] {509, 740, 694, 601};
        var armor = new int[] {3, 8, 6, 3};
        wearer.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ArmorGear.item(EquipmentSlot.CHEST)));
        h.assertTrue(ArmorGear.count(wearer) == 0 && !ArmorGear.worn(wearer, EquipmentSlot.MAINHAND), "wrong slot");
        for (int i = 0; i < slots.length; i++) {
            var slot = slots[i];
            var piece = (ArmorItem)ArmorGear.item(slot);
            var stack = new ItemStack(piece);
            h.assertTrue(piece.getEquipmentSlot() == slot && piece.getDefense() == armor[i], "slot or defense " + slot);
            h.assertTrue(stack.getMaxDamage() == durability[i] && stack.isEnchantable()
                    && !stack.isEnchanted() && piece.isValidRepairItem(stack, new ItemStack(Items.NETHERITE_INGOT)),
                    "durability or repair " + slot);
            h.assertTrue(net.minecraft.world.item.enchantment.Enchantments.ALL_DAMAGE_PROTECTION.canEnchant(stack), "protection " + slot);
            wearer.setItemSlot(slot, stack);
            h.assertTrue(ArmorGear.worn(wearer, slot) && ArmorGear.count(wearer) == i + 1, "count " + slot);
        }
        h.assertTrue(TwfFinalBoss.RELICS.size() == 6, "weapons only in relic pool");
        h.assertTrue(ArmorGear.exempt(wearer.damageSources().genericKill())
                && ArmorGear.exempt(wearer.damageSources().fellOutOfWorld())
                && !ArmorGear.exempt(wearer.damageSources().mobAttack(wearer)), "scripted damage");
        h.runAfterDelay(4, () -> {
            h.assertTrue(wearer.getAttributeValue(Attributes.ARMOR) == base + 20
                    && wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 12
                    && Math.abs(wearer.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) -
                        wearer.getAttributeBaseValue(Attributes.KNOCKBACK_RESISTANCE) - .4) < .00001, "equipped set totals");
            wearer.discard();
            h.succeed();
        });
    }

    @GameTest(template="arena", batch="armor_gear")
    public static void armorFrameRoundTrip(GameTestHelper h) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var frame = new ArmorSignal.Frame(310, "impact", new Vec3(-16177215.75, 80.5, 3145727.5),
                    new Vec3(-1, 0, 0), 11, Integer.MAX_VALUE);
            frame.write(buf);
            h.assertTrue(frame.equals(ArmorSignal.Frame.read(buf)) && !buf.isReadable(), "signal codec");
        } finally { buf.release(); }
        h.succeed();
    }
}
