package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.core.registries.Registries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class KnightRegistry {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, TwfFinalBoss.ID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, TwfFinalBoss.ID);
    private static final DeferredRegister<Item> TROPHIES = DeferredRegister.create(Registries.ITEM, TwfFinalBoss.ID);
    static final DeferredHolder<Item, ? extends Item> CROWN=TROPHIES.register("apocalypse_crown",SealRewards.Crown::new);
    static final DeferredHolder<Block, ? extends Block> TROPHY_BLOCK=BLOCKS.register("apocalypse_knight_trophy",KnightTrophy::new);
    static final DeferredHolder<Item, ? extends Item> TROPHY=TROPHIES.register("apocalypse_knight_trophy",()->
            new net.minecraft.world.item.BlockItem(TROPHY_BLOCK.get(),new Item.Properties().rarity(Rarity.EPIC).fireResistant()));
    static final DeferredHolder<EntityType<?>, EntityType<GarrisonPin>> PIN=TYPES.register("star_shuttle",
            ()->EntityType.Builder.of(GarrisonPin::new,MobCategory.MISC).sized(.9f,1.6f)
                    .noSave().noSummon().clientTrackingRange(8).build("twffinalboss:star_shuttle"));
    static final DeferredHolder<EntityType<?>, EntityType<GarrisonBolt>> BOLT=TYPES.register("garrison_bolt",
            ()->EntityType.Builder.of(GarrisonBolt::new,MobCategory.MISC).sized(.21f,.21f)
                    .noSave().noSummon().clientTrackingRange(8).updateInterval(1).build("twffinalboss:garrison_bolt"));
    static final DeferredHolder<EntityType<?>, EntityType<ApocalypseKnight>> KNIGHT = TYPES.register("apocalypse_knight",
            () -> EntityType.Builder.of(ApocalypseKnight::new, MobCategory.MONSTER)
                    .sized(2.05f,3.35f).fireImmune().clientTrackingRange(12).updateInterval(1)
                    .noSave().build("twffinalboss:apocalypse_knight"));
    static final DeferredHolder<EntityType<?>, EntityType<StrawMan>> STRAW = TYPES.register("straw_man",
            () -> EntityType.Builder.of(StrawMan::new,MobCategory.MISC)
                    .sized(.82f,2.25f).fireImmune().clientTrackingRange(12).updateInterval(1)
                    .noSave().noSummon().build("twffinalboss:straw_man"));
    static final DeferredHolder<EntityType<?>, EntityType<Sigil>> SIGIL = TYPES.register("tower_sigil",
            () -> EntityType.Builder.of(Sigil::new, MobCategory.MISC)
                    .sized(.95f,1.65f).fireImmune().clientTrackingRange(10).updateInterval(1)
                    .noSave().noSummon().build("twffinalboss:tower_sigil"));
    static final DeferredHolder<Block, ? extends Block> FLOOR = BLOCKS.register("twilight_dais", TowerFloor::new);
    static final DeferredHolder<Block, ? extends Block> SLEEPING_FIELD = BLOCKS.register("sleeping_field", SleepingField::new);
    static final DeferredHolder<Block, ? extends Block> YELLOW_FIELD = BLOCKS.register("yellow_force_field", YellowField::new);

    public static void register(IEventBus bus, ModContainer context) {
        if (FMLEnvironment.dist == Dist.CLIENT) KnightVisuals.config(context);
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
        bus.addListener(Fx::init);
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

