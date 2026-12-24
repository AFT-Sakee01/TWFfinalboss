package dev.twf.finalboss.boss.armor.model;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.smith.ArmorTrim;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid=TwfFinalBoss.ID, value=Dist.CLIENT)
public final class ArmorModels implements IClientItemExtensions {
    private static final ArmorModels INSTANCE = new ArmorModels();
    private static volatile ArmorMesh mesh;

    private ArmorModels() {}

    @SubscribeEvent
    public static void install(RegisterClientExtensionsEvent event) {
        event.registerItem(INSTANCE, ArmorGear.item(EquipmentSlot.HEAD), ArmorGear.item(EquipmentSlot.CHEST),
                ArmorGear.item(EquipmentSlot.LEGS), ArmorGear.item(EquipmentSlot.FEET));
    }

    @SubscribeEvent
    public static void resources(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> mesh = ArmorMesh.load(manager));
    }

    @Override
    public Model getGenericArmorModel(LivingEntity wearer, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
        ArmorMesh current = mesh;
        if (current == null) return original;
        boolean crown = slot == EquipmentSlot.HEAD && ArmorTrim.crowned(stack);
        boolean chain = slot == EquipmentSlot.CHEST && ArmorTrim.brokenChain(stack);
        boolean slim = slot == EquipmentSlot.CHEST && wearer instanceof AbstractClientPlayer player
                && player.getSkin().model() == PlayerSkin.Model.SLIM;
        // No item, entity or per-player cosmetic state is kept across draws.
        float trail = slot == EquipmentSlot.CHEST
                ? WornArmor.capeAngle(original, wearer.walkAnimation.speed(), wearer.isFallFlying() || wearer.isVisuallySwimming())
                : 0;
        return new WornArmor(current, original, slot, crown, chain, slim, trail);
    }
}
