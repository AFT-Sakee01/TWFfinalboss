package dev.twf.finalboss.boss.armor;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.fx.ArmorFx;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=TwfFinalBoss.ID, value=Dist.CLIENT)
public final class ArmorKeys {
    private ArmorKeys() {}
    private static boolean held;
    public static final KeyMapping GUARD = new KeyMapping("key.twffinalboss.guard", GLFW.GLFW_KEY_G, "key.categories.misc");

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        event.register(GUARD);
        ArmorSignal.receive = f -> ArmorFx.receive(f.id(), f.cue(), f.origin(), f.vector(), f.a(), f.b());
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!GUARD.isDown()) held = false;
        if (!GUARD.consumeClick()) return;
        while (GUARD.consumeClick()) { /* Coalesce key repeats within a tick. */ }
        if (held) return;
        held = GUARD.isDown();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()
                && ArmorGear.count(mc.player) == 4) ArmorSignal.request();
    }
}
