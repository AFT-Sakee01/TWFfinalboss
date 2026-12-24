package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class KnightRegistry {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwfFinalBoss.ID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, TwfFinalBoss.ID);
    private static final DeferredRegister<Item> TROPHIES = DeferredRegister.create(ForgeRegistries.ITEMS, TwfFinalBoss.ID);
    static final RegistryObject<Item> CROWN=TROPHIES.register("apocalypse_crown",SealRewards.Crown::new);
    static final RegistryObject<Block> TROPHY_BLOCK=BLOCKS.register("apocalypse_knight_trophy",KnightTrophy::new);
    static final RegistryObject<Item> TROPHY=TROPHIES.register("apocalypse_knight_trophy",()->
            new net.minecraft.world.item.BlockItem(TROPHY_BLOCK.get(),new Item.Properties().rarity(Rarity.EPIC).fireResistant()));
    static final RegistryObject<EntityType<GarrisonPin>> PIN=TYPES.register("star_shuttle",
            ()->EntityType.Builder.of(GarrisonPin::new,MobCategory.MISC).sized(.9f,1.6f)
                    .noSave().noSummon().clientTrackingRange(8).build("twffinalboss:star_shuttle"));
    static final RegistryObject<EntityType<GarrisonBolt>> BOLT=TYPES.register("garrison_bolt",
            ()->EntityType.Builder.of(GarrisonBolt::new,MobCategory.MISC).sized(.21f,.21f)
                    .noSave().noSummon().clientTrackingRange(8).updateInterval(1).build("twffinalboss:garrison_bolt"));
    static final RegistryObject<EntityType<ApocalypseKnight>> KNIGHT = TYPES.register("apocalypse_knight",
            () -> EntityType.Builder.of(ApocalypseKnight::new, MobCategory.MONSTER)
                    .sized(2.05f,3.35f).fireImmune().clientTrackingRange(12).updateInterval(1)
                    .noSave().build("twffinalboss:apocalypse_knight"));
    static final RegistryObject<EntityType<StrawMan>> STRAW = TYPES.register("straw_man",
            () -> EntityType.Builder.of(StrawMan::new,MobCategory.MISC)
                    .sized(.82f,2.25f).fireImmune().clientTrackingRange(12).updateInterval(1)
                    .noSave().noSummon().build("twffinalboss:straw_man"));
    static final RegistryObject<EntityType<Sigil>> SIGIL = TYPES.register("tower_sigil",
            () -> EntityType.Builder.of(Sigil::new, MobCategory.MISC)
                    .sized(.95f,1.65f).fireImmune().clientTrackingRange(10).updateInterval(1)
                    .noSave().noSummon().build("twffinalboss:tower_sigil"));
    static final RegistryObject<Block> FLOOR = BLOCKS.register("twilight_dais", TowerFloor::new);
    static final RegistryObject<Block> SLEEPING_FIELD = BLOCKS.register("sleeping_field", SleepingField::new);
    static final RegistryObject<Block> YELLOW_FIELD = BLOCKS.register("yellow_force_field", YellowField::new);

    @SubscribeEvent
    @SuppressWarnings("removal")
    public static void register(FMLConstructModEvent event) {
        var context=FMLJavaModLoadingContext.get();
        var bus=context.getModEventBus();
        context.registerConfig(ModConfig.Type.COMMON,KnightConfig.SPEC,"twffinalboss-knight.toml");
        for(var kind:GarrisonKind.values()) kind.register(TYPES);
        for(String name:new String[]{"shuttle_brooch","crescent_pendulum","sunforge_crest",
                "shackle_heart","storm_key","rotthorn_seed"})
            TROPHIES.register(name,()->new Item(new Item.Properties().rarity(Rarity.RARE)));
        dev.twf.finalboss.boss.armor.ArmorGear.register(bus, TROPHIES);
        dev.twf.finalboss.boss.armor.smith.ArmorSmithing.register(bus);
        TROPHIES.register(bus);
        TYPES.register(bus);
        BLOCKS.register(bus);
        bus.addListener(KnightRegistry::attributes);
        Fx.init();
    }

    public static Item crownItem() { return CROWN.get(); }

    private static void attributes(EntityAttributeCreationEvent e) {
        for(var kind:GarrisonKind.values()) e.put(kind.type(),kind.attributes());
        e.put(STRAW.get(),net.minecraft.world.entity.LivingEntity.createLivingAttributes().build());
        e.put(KNIGHT.get(), Mob.createMobAttributes().add(Attributes.MAX_HEALTH,KnightConfig.DEFAULT_HEALTH)
                .add(Attributes.MOVEMENT_SPEED,0).add(Attributes.ATTACK_DAMAGE,8)
                .add(Attributes.KNOCKBACK_RESISTANCE,1).build());
    }
}
