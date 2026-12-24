package dev.twf.finalboss.boss.armor;

import dev.twf.finalboss.TwfFinalBoss;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ArmorGear {
    private ArmorGear() {}
    private static final EnumMap<EquipmentSlot, DeferredHolder<Item, ? extends Item>> PIECES = new EnumMap<>(EquipmentSlot.class);
    private static final List<EquipmentSlot> SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, TwfFinalBoss.ID);
    private static final DeferredHolder<ArmorMaterial, ArmorMaterial> MATERIAL = MATERIALS.register("final_toll", () ->
            new ArmorMaterial(Map.of(ArmorItem.Type.HELMET, 3, ArmorItem.Type.CHESTPLATE, 8,
                    ArmorItem.Type.LEGGINGS, 6, ArmorItem.Type.BOOTS, 3), 15, SoundEvents.ARMOR_EQUIP_NETHERITE,
                    () -> Ingredient.of(Items.NETHERITE_INGOT),
                    List.of(new ArmorMaterial.Layer(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, "final_toll"))),
                    3f, .1f));

    public static void register(IEventBus bus, DeferredRegister<Item> items) {
        MATERIALS.register(bus);
        PIECES.put(EquipmentSlot.HEAD, items.register("starbound_helmet", () -> new Piece(ArmorItem.Type.HELMET)));
        PIECES.put(EquipmentSlot.CHEST, items.register("sundered_bell_chestplate", () -> new Piece(ArmorItem.Type.CHESTPLATE)));
        PIECES.put(EquipmentSlot.LEGS, items.register("stormstride_leggings", () -> new Piece(ArmorItem.Type.LEGGINGS)));
        PIECES.put(EquipmentSlot.FEET, items.register("thorncrown_boots", () -> new Piece(ArmorItem.Type.BOOTS)));
        TwfFinalBoss.includeArmor(SLOTS.stream().map(PIECES::get).toList());
        bus.addListener(ArmorGear::populate);
    }

    private static void populate(BuildCreativeModeTabContentsEvent event) {
        if (!CreativeModeTabs.COMBAT.equals(event.getTabKey())) return;
        for (var slot : SLOTS)
            event.accept(item(slot));
    }

    public static Item item(EquipmentSlot slot) {
        var piece = PIECES.get(slot);
        if (piece == null) throw new IllegalArgumentException("No Final Toll armor for " + slot);
        return piece.get();
    }

    public static boolean worn(LivingEntity entity, EquipmentSlot slot) {
        var piece = PIECES.get(slot);
        return piece != null && entity.getItemBySlot(slot).is(piece.get());
    }

    public static int count(LivingEntity entity) {
        int count = 0;
        for (var slot : PIECES.keySet()) if (worn(entity, slot)) count++;
        return count;
    }

    /** The tower field still uses vanilla armour, but bypasses every set bonus. */
    public interface Unwardable {}

    public static boolean exempt(DamageSource source) {
        return source instanceof Unwardable || source.is(DamageTypes.GENERIC_KILL)
                || source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.OUTSIDE_BORDER)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.BYPASSES_EFFECTS);
    }

    private static final class Piece extends ArmorItem {
        Piece(Type type) {
            super(MATERIAL, type, new Item.Properties().fireResistant().rarity(Rarity.EPIC)
                    .durability(Math.round(type.getDurability(37) * 1.25f)));
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".skill").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("armor.twffinalboss.pair").withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("armor.twffinalboss.full", Component.keybind("key.twffinalboss.guard")).withStyle(ChatFormatting.GOLD));
        }
    }
}
