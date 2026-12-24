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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ArmorGear {
    private ArmorGear() {}
    private static final EnumMap<EquipmentSlot, RegistryObject<Item>> PIECES = new EnumMap<>(EquipmentSlot.class);
    private static final List<EquipmentSlot> SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final ArmorMaterial MATERIAL = new ArmorMaterial() {
        @Override public int getDurabilityForType(ArmorItem.Type type) {
            return Math.round(ArmorMaterials.NETHERITE.getDurabilityForType(type) * 1.25f);
        }
        @Override public int getDefenseForType(ArmorItem.Type type) { return ArmorMaterials.NETHERITE.getDefenseForType(type); }
        @Override public int getEnchantmentValue() { return 15; }
        @Override public SoundEvent getEquipSound() { return ArmorMaterials.NETHERITE.getEquipSound(); }
        @Override public Ingredient getRepairIngredient() { return Ingredient.of(Items.NETHERITE_INGOT); }
        @Override public String getName() { return TwfFinalBoss.ID + ":final_toll"; }
        @Override public float getToughness() { return 3f; }
        @Override public float getKnockbackResistance() { return .1f; }
    };

    public static void register(IEventBus bus, DeferredRegister<Item> items) {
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
            super(MATERIAL, type, new Item.Properties().fireResistant().rarity(Rarity.EPIC));
        }

        @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> sink) {
            dev.twf.finalboss.boss.armor.model.ArmorModels.install(sink);
        }

        @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".skill").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("armor.twffinalboss.pair").withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("armor.twffinalboss.full", Component.keybind("key.twffinalboss.guard")).withStyle(ChatFormatting.GOLD));
        }
    }
}
