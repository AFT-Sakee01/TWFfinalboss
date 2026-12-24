package dev.twf.finalboss.boss.armor;

import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.fx.ArmorFx;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID, value=Dist.CLIENT)
public final class ArmorKeys {
    private ArmorKeys() {}
    private static boolean held;
    public static final KeyMapping GUARD = new KeyMapping("key.twffinalboss.guard", GLFW.GLFW_KEY_G, "key.categories.misc");

    @Mod.EventBusSubscriber(modid=TwfFinalBoss.ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
            event.register(GUARD);
            ArmorSignal.receive = f -> ArmorFx.receive(f.id(), f.cue(), f.origin(), f.vector(), f.a(), f.b());
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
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
