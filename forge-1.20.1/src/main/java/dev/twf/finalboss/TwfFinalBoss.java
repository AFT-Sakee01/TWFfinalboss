package dev.twf.finalboss;

import dev.twf.finalboss.weapon.bell.FourRidersBellItem;
import dev.twf.finalboss.weapon.crossbow.StormCrossbowItem;
import dev.twf.finalboss.weapon.greatsword.HoofGreatswordItem;
import dev.twf.finalboss.weapon.lance.TollLanceItem;
import dev.twf.finalboss.weapon.shield.MirrorBucklerItem;
import dev.twf.finalboss.weapon.staff.EclipseStaffItem;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(TwfFinalBoss.ID)
public final class TwfFinalBoss {
    public static final String ID = "twffinalboss";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final List<RegistryObject<Item>> RELICS = List.of(
            ITEMS.register("toll_lance", TollLanceItem::new),
            ITEMS.register("hoof_greatsword", HoofGreatswordItem::new),
            ITEMS.register("mirror_buckler", MirrorBucklerItem::new),
            ITEMS.register("storm_crossbow", StormCrossbowItem::new),
            ITEMS.register("eclipse_staff", EclipseStaffItem::new),
            ITEMS.register("four_riders_bell", FourRidersBellItem::new));

    // Keep the weapon list separate: only those six trigger the knight's reprisal.
    private static List<RegistryObject<Item>> equipment = RELICS;

    public static List<RegistryObject<Item>> equipment() {
        return equipment;
    }

    /** Called during armor registration in the full mod. Preserve legacy weapon numbers 1–6. */
    public static void includeArmor(List<RegistryObject<Item>> armor) {
        equipment = Stream.concat(RELICS.stream(), armor.stream()).toList();
    }

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("relics",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.twffinalboss.relics"))
                    .icon(() -> new ItemStack(RELICS.get(0).get()))
                    .displayItems((parameters, output) -> equipment().forEach(item -> output.accept(item.get())))
                    .build());

    public TwfFinalBoss(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        ITEMS.register(bus);
        TABS.register(bus);
    }
}
