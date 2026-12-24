package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.boss.armor.ArmorGear;
import dev.twf.finalboss.boss.armor.smith.ArmorTrim;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class ArmorSmithingGameTests {
    private static final BlockPos TABLE = new BlockPos(5, 1, 5);
    private static final ResourceLocation VICTORY = id("armor/final_toll");
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("twffinalboss", path);
    }

    // Use the GameTest world's PlayerList and disk-backed advancement data. A fake
    // player can have a null/no-op advancement tracker and cannot test reconnection.
    private static final class Login implements AutoCloseable {
        final EmbeddedChannel channel;
        final ServerPlayer player;

        Login(GameTestHelper h, GameProfile profile) {
            var level = h.getLevel();
            var server = level.getServer();
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            // Other loaded mods can send their own play payloads during PlayerList sync.
            net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
            var cookie = new CommonListenerCookie(profile, 0, net.minecraft.server.level.ClientInformation.createDefault(),
                    false, ConnectionType.NEOFORGE);
            player = new ServerPlayer(server, level, profile, cookie.clientInformation());
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(Vec3.atCenterOf(h.absolutePos(TABLE).south()));
        }

        @Override public void close() {
            if (player.containerMenu != player.inventoryMenu) player.closeContainer();
            player.serverLevel().getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }

    private static boolean done(ServerPlayer player, ResourceLocation id) {
        var advancement = player.serverLevel().getServer().getAdvancements().get(id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void use(GameTestHelper h, ServerPlayer player) {
        var table = h.absolutePos(TABLE);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
    }

    private static SmithingMenu open(GameTestHelper h, ServerPlayer player) {
        player.setShiftKeyDown(false);
        use(h, player);
        h.assertTrue(player.containerMenu instanceof SmithingMenu, "expected a normal smithing menu");
        return (SmithingMenu) player.containerMenu;
    }

    private static void inputs(GameTestHelper h, SmithingMenu menu, ItemStack original, Item addition) {
        ItemStack[] inputs = { new ItemStack(Items.AMETHYST_SHARD, 3), original, new ItemStack(addition, 2) };
        for (int i = 0; i < inputs.length; i++) {
            h.assertTrue(menu.getSlot(i).mayPlace(inputs[i]), "smithing slot refused ingredient " + i);
            menu.getSlot(i).set(inputs[i]);
        }
    }

    private static void name(ItemStack stack, String name) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
    }

    private static ItemStack upgrade(GameTestHelper h, ServerPlayer player, SmithingMenu menu,
                                     EquipmentSlot slot, Item base, Item addition, int remaining) {
        var original = new ItemStack(base);
        var unbreaking = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.UNBREAKING);
        name(original, "Last Light");
        original.enchant(unbreaking, 3);
        original.setDamageValue(original.getMaxDamage() - remaining);
        var copy = original.copy();
        inputs(h, menu, original, addition);
        var output = menu.getSlot(3);
        h.assertTrue(output.getItem().is(ArmorGear.item(slot)) && output.mayPickup(player), "upgrade locked " + slot);
        h.assertTrue(ItemStack.matches(copy, original), "input changed during preview");
        if (slot == EquipmentSlot.HEAD) {
            var advancement = h.getLevel().getServer().getAdvancements().get(VICTORY);
            player.getAdvancements().revoke(advancement, "done");
            menu.clicked(3, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(!output.mayPickup(player) && menu.getSlot(1).hasItem(), "stale preview bypassed lock");
            SealRewards.victory(2, List.of(player));
        }
        menu.clicked(3, 0, ClickType.PICKUP, player);
        var result = menu.getCarried();
        h.assertTrue(result.is(ArmorGear.item(slot)) && result.getCount() == 1, "wrong result " + slot);
        h.assertTrue(result.getHoverName().equals(copy.getHoverName())
                && EnchantmentHelper.getItemEnchantmentLevel(unbreaking, result) == 3, "lost name or enchantment");
        h.assertTrue(result.getMaxDamage() - result.getDamageValue()
                == Math.round(remaining * (double)result.getMaxDamage() / copy.getMaxDamage()), "durability ratio " + slot);
        h.assertTrue(menu.getSlot(0).getItem().getCount() == 2 && !menu.getSlot(1).hasItem()
                && menu.getSlot(2).getItem().getCount() == 1 && !output.hasItem(), "incorrect input consumption");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(3, 0, ClickType.QUICK_MOVE, player);
        h.assertTrue(!output.hasItem() && player.getInventory().countItem(ArmorGear.item(slot)) == 0, "duplicate result");
        return result;
    }

    @GameTest(template="arena", batch="armor_smith")
    public static void armorRecipeSync(GameTestHelper h) {
        var level = h.getLevel();
        var manager = level.getRecipeManager();
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
        try {
            for (String piece : List.of("starbound_helmet", "sundered_bell_chestplate", "stormstride_leggings", "thorncrown_boots")) {
                var original = manager.byKey(id("armor/" + piece)).orElseThrow();
                ClientboundUpdateRecipesPacket.STREAM_CODEC.encode(buf, new ClientboundUpdateRecipesPacket(List.of(original)));
                var decoded = ClientboundUpdateRecipesPacket.STREAM_CODEC.decode(buf).getRecipes().get(0);
                h.assertTrue(original.equals(decoded) && original.value().equals(decoded.value()) && !buf.isReadable(), "recipe sync " + piece);
            }
        } finally {
            buf.release();
        }
        var recipe = (SmithingRecipe)manager.byKey(id("armor/starbound_helmet")).orElseThrow().value();
        var automation = new SmithingRecipeInput(new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.NETHERITE_HELMET),
                new ItemStack(Items.CHAIN));
        h.assertTrue(!recipe.matches(automation, level) && recipe.assemble(automation, level.registryAccess()).isEmpty(),
                "detached recipe produced an item without a smith");
        h.succeed();
    }

    @GameTest(template="arena", batch="armor_smith")
    public static void personalSmithing(GameTestHelper h) {
        h.setBlock(TABLE, Blocks.SMITHING_TABLE);
        var profile = new GameProfile(UUID.randomUUID(), "TollSmith");
        ItemStack crown;
        ItemStack bare;
        try (var session = new Login(h, profile)) {
            var player = session.player;
            for (var type : List.of(GameType.CREATIVE, GameType.SPECTATOR)) {
                player.setGameMode(type);
                SealRewards.victory(0, List.of(player));
                h.assertTrue(!done(player, VICTORY) && player.getInventory().countItem(KnightRegistry.crownItem()) == 0,
                        "ineligible mode rewarded " + type);
            }
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(0);
            SealRewards.victory(7, List.of(player));
            h.assertTrue(!done(player, VICTORY) && !done(player, id("seals/lonely_king")), "dead player rewarded");
            player.setHealth(player.getMaxHealth());
            for (int mask = 1; mask <= 6; mask++) {
                SealRewards.victory(mask, List.of(player));
                h.assertTrue(done(player, VICTORY) && !done(player, id("seals/lonely_king"))
                        && !done(player, id("seals/defy_fate")), "wrong partial-seal victory " + mask);
                if (mask < 6) player.getAdvancements().revoke(
                        h.getLevel().getServer().getAdvancements().get(VICTORY), "done");
            }
            for (String piece : List.of("starbound_helmet", "sundered_bell_chestplate", "stormstride_leggings", "thorncrown_boots")) {
                h.assertTrue(player.getRecipeBook().contains(id("armor/" + piece)), "missing recipe " + piece);
            }
            var menu = open(h, player);
            inputs(h, menu, new ItemStack(Items.NETHERITE_BOOTS), Items.CHAIN);
            h.assertTrue(!menu.getSlot(3).hasItem(), "mismatched armor and addition");
            menu.getSlot(1).set(new ItemStack(Items.DIAMOND_HELMET));
            h.assertTrue(!menu.getSlot(3).hasItem(), "wrong base accepted");
            menu.getSlot(0).set(new ItemStack(Items.QUARTZ));
            menu.getSlot(1).set(new ItemStack(Items.NETHERITE_HELMET));
            h.assertTrue(!menu.getSlot(3).hasItem(), "wrong template accepted");
            inputs(h, menu, new ItemStack(Items.NETHERITE_HELMET), Items.CHAIN);
            try (var guest = new Login(h, new GameProfile(UUID.randomUUID(), "TollGuest"))) {
                var visitor = guest.player;
                var recipe = id("armor/starbound_helmet");
                visitor.awardRecipesByKey(List.of(recipe));
                var other = open(h, visitor);
                inputs(h, other, new ItemStack(Items.NETHERITE_HELMET), Items.CHAIN);
                other.clicked(3, 0, ClickType.QUICK_MOVE, visitor);
                h.assertTrue(visitor.getRecipeBook().contains(recipe) && !done(visitor, VICTORY)
                        && !other.getSlot(3).hasItem() && other.getSlot(1).hasItem() && menu.getSlot(3).hasItem(),
                        "recipe book or another player's identical menu bypassed lock");
                other.getSlot(0).set(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
                other.getSlot(1).set(new ItemStack(Items.DIAMOND_HELMET));
                other.getSlot(2).set(new ItemStack(Items.NETHERITE_INGOT));
                h.assertTrue(other.getSlot(3).getItem().is(Items.NETHERITE_HELMET), "vanilla upgrade blocked");
            }
            bare = upgrade(h, player, menu, EquipmentSlot.HEAD, Items.NETHERITE_HELMET, Items.CHAIN, 1);
            var chest = upgrade(h, player, menu, EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE, Items.BELL, 293);
            upgrade(h, player, menu, EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS, Items.LIGHTNING_ROD, 219);
            upgrade(h, player, menu, EquipmentSlot.FEET, Items.NETHERITE_BOOTS, Items.SWEET_BERRIES,
                    new ItemStack(Items.NETHERITE_BOOTS).getMaxDamage());
            player.closeContainer();
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, chest);
            use(h, player);
            h.assertTrue(!ArmorTrim.brokenChain(player.getMainHandItem()), "unearned chain");
            var victory = h.getLevel().getServer().getAdvancements().get(VICTORY);
            player.getAdvancements().revoke(victory, "done");
            SealRewards.victory(7, List.of(player));
            h.assertTrue(done(player, VICTORY) && done(player, id("seals/lonely_king"))
                    && player.getInventory().countItem(KnightRegistry.crownItem()) == 0, "broken-seal route");
            use(h, player);
            h.assertTrue(ArmorTrim.brokenChain(player.getMainHandItem()), "missing chain");
            use(h, player);
            h.assertTrue(ItemStack.matches(chest, player.getMainHandItem()), "restoring chain changed chest");
            player.getAdvancements().revoke(victory, "done");
            SealRewards.victory(0, List.of(player));
            h.assertTrue(done(player, VICTORY) && done(player, id("seals/defy_fate"))
                    && player.getInventory().countItem(KnightRegistry.crownItem()) == 1, "intact-seal route");
            var inventory = player.getInventory();
            crown = inventory.removeItemNoUpdate(inventory.findSlotMatchingItem(new ItemStack(KnightRegistry.crownItem())));
            name(crown, "Solstice");
            player.setItemInHand(InteractionHand.MAIN_HAND, bare.copy());
            player.setItemInHand(InteractionHand.OFF_HAND, crown.copy());
            use(h, player);
            h.assertTrue(ArmorTrim.crowned(player.getMainHandItem()) && player.getOffhandItem().isEmpty(), "attach failed");
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND));
            use(h, player);
            h.assertTrue(player.getOffhandItem().is(Items.DIAMOND) && ArmorTrim.crowned(player.getMainHandItem()),
                    "occupied offhand overwritten");
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
        try (var reconnect = new Login(h, profile)) {
            var player = reconnect.player;
            h.assertTrue(done(player, VICTORY) && player.getRecipeBook().contains(id("armor/starbound_helmet"))
                    && ArmorTrim.crowned(player.getMainHandItem()), "reconnection lost unlock or crown");
            player.setShiftKeyDown(true);
            var inventory = player.getInventory();
            for (int i = 1; i < 36; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
            use(h, player);
            h.assertTrue(ItemStack.matches(bare, player.getMainHandItem()) && ItemStack.matches(crown, player.getOffhandItem()),
                    "full inventory did not recover the original named crown and helmet");
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            use(h, player);
            h.assertTrue(player.getOffhandItem().isEmpty() && !ArmorTrim.crowned(player.getMainHandItem()), "duplicated crown");
            inventory.clearContent();
            var menu = open(h, player);
            inputs(h, menu, new ItemStack(Items.NETHERITE_BOOTS), Items.SWEET_BERRIES);
            menu.clicked(3, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(inventory.countItem(ArmorGear.item(EquipmentSlot.FEET)) == 1 && !menu.getSlot(1).hasItem(),
                    "shift smithing after reconnect failed");
        }
        h.succeed();
    }
}
