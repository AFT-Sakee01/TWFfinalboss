package dev.twf.finalboss;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Opt-in client startup check. Only compiled with test sources, never shipped. */
@Mod.EventBusSubscriber(modid = TwfFinalBoss.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private static boolean complete;

    @SubscribeEvent
    @SuppressWarnings("deprecation")
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || complete || !Boolean.getBoolean("twffinalboss.smokeClient")) return;
        var client = Minecraft.getInstance();
        if (client.getOverlay() != null || client.screen == null) return;
        complete = true;
        for (var item : TwfFinalBoss.RELICS) {
            var stack = new ItemStack(item.get());
            var model = client.getItemRenderer().getModel(stack, null, null, 0);
            var sprite = model.getParticleIcon().contents().name();
            if (model == client.getModelManager().getMissingModel()
                    || sprite.equals(MissingTextureAtlasSprite.getLocation())
                    || !I18n.exists(stack.getDescriptionId())) {
                throw new AssertionError("Missing client resources for " + item.getId());
            }
            LogUtils.getLogger().info("Relic model {} | {} | {}", item.getId(), sprite, stack.getHoverName().getString());
            String[] predicates = switch (item.getId().getPath()) {
                case "hoof_greatsword" -> new String[] {"hoofprints"};
                case "mirror_buckler" -> new String[] {"blocking", "away"};
                case "storm_crossbow" -> new String[] {"storm_bolts"};
                case "eclipse_staff" -> new String[] {"moon_out"};
                default -> new String[0];
            };
            for (String predicate : predicates) {
                var key = ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID, predicate);
                if (ItemProperties.getProperty(item.get(), key) == null)
                    throw new AssertionError("Unregistered model predicate " + key);
            }
            if (item.getId().getPath().equals("storm_crossbow")) {
                for (int bolts = 1; bolts <= 3; bolts++) {
                    stack.getOrCreateTag().putInt("StormBolts", bolts);
                    var loaded = client.getItemRenderer().getModel(stack, null, null, 0);
                    if (!loaded.getParticleIcon().contents().name().getPath().equals("item/storm_crossbow_" + bolts))
                        throw new AssertionError("Wrong model for " + bolts + " bolts");
                }
            }
        }
        LogUtils.getLogger().info("Relic client smoke check passed for {} items", TwfFinalBoss.RELICS.size());
        client.stop();
    }
}
