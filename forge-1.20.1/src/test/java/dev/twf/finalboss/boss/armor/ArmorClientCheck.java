package dev.twf.finalboss.boss.armor;

import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import dev.twf.finalboss.boss.armor.stars.StarCatch;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.client.ParticleStatus;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Test source set only. Called after KnightBattleSmoke verifies ownership of its new, local flat world. */
@Mod.EventBusSubscriber(modid=TwfFinalBoss.ID, value=Dist.CLIENT)
public final class ArmorClientCheck {
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final boolean MESH = "MESH".equalsIgnoreCase(System.getProperty("twffinalboss.renderer"));
    private static boolean broken, breakShot;
    private static int tick, stars, opened, ward, salvo, cast, fired, pressed;
    private static boolean ready, normalShot, wingShot, hudShot, lowShot, spent, released;
    private static volatile String error;
    private static Method position, rotation;
    private static int lastFrame, frames;
    private static boolean rear, aimed, warning, warningShot;
    private static Vec3 offset;
    private static final Vec3 CENTER = new Vec3(.5, -60, .5);

    private static void arena(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(12850);
        for (int x=-18; x<=18; x++) for (int z=-18; z<=18; z++) {
            double r = Math.hypot(x,z);
            if (r > 18.4) continue;
            var block = (r<2 || r>16) ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.DEEPSLATE_TILES;
            if (Math.abs(r-10)<.43 || Math.abs(r-4.5)<.4) block = Blocks.POLISHED_BASALT;
            if (Math.abs(r-10)<.55 && (x==0 || z==0 || Math.abs(x)==5 || Math.abs(z)==5))
                block = Blocks.OCHRE_FROGLIGHT;
            if (x==0 && z==0) block = Blocks.PEARLESCENT_FROGLIGHT;
            level.setBlockAndUpdate(new BlockPos(x,-61,z), block.defaultBlockState());
            if (r > 16.9) {
                int height = (x%8==0 || z%8==0) ? 5 : 2;
                for (int y=1; y<=height; y++)
                    level.setBlockAndUpdate(new BlockPos(x,-61+y,z), (y==4 ? Blocks.SEA_LANTERN :
                            y==5 ? Blocks.CHISELED_DEEPSLATE : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState());
            }
        }
        player.setGameMode(GameType.SURVIVAL);
        player.connection.teleport(CENTER.x, CENTER.y, CENTER.z, 0, 0);
        for (var slot:SLOTS) player.setItemSlot(slot, new ItemStack(ArmorGear.item(slot)));
    }

    private static void shoot(ServerPlayer player, boolean aim) {
        var level = player.serverLevel();
        var archer = EntityType.PILLAGER.create(level);
        archer.setNoAi(true);
        archer.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.INVISIBILITY, 300, 0, false, false));
        archer.moveTo(CENTER.x + .94, CENTER.y, CENTER.z - 11, 0, 0);
        level.addFreshEntity(archer);
        Arrow arrow = new Arrow(level, archer);
        arrow.setPos(CENTER.x + (aim ? 0 : .94), CENTER.y + 1.25, CENTER.z - (aim ? 13 : 8));
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(0,0,1.1);
        level.addFreshEntity(arrow);
        LogUtils.getLogger().info("Armor test arrow, prior stars {}", StarCatch.count(player));
    }

    private static void observe(Minecraft mc, ArmorSignal.Frame f) {
        if (!mc.isSameThread()) throw new IllegalStateException("signal off render thread");
        if (mc.player == null || f.id() != mc.player.getId()) return;
        LogUtils.getLogger().info("Armor signal {} {} {} at {}", f.cue(), f.a(), f.b(), tick);
        switch (f.cue()) {
            case "warn" -> warning = f.b() > 0;
            case "stars" -> { spent |= stars == 3 && f.a() == 0; stars = f.a(); }
            case "open" -> { opened = tick; cast = f.a(); }
            case "ward" -> ward = f.a();
            case "break" -> { released = true; broken = f.b() == 1; }
            case "salvo" -> {
                if (f.a() != cast || f.b() != 10 || Math.abs(f.vector().length()-1) > 1e-5)
                    throw new IllegalStateException("salvo metadata");
                salvo = tick;
            }
        }
    }

    public static boolean tick(Minecraft mc) throws IOException {
        if (error != null) throw new IOException(error);
        if (++tick == 1) {
            var receiver = ArmorSignal.receive;
            ArmorSignal.receive = f -> { observe(mc, f); receiver.accept(f); };
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.fov().set(58);
            mc.options.gamma().set(1.0);
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.execute(() -> arena(server.getPlayerList().getPlayer(id)));
            offset = new Vec3(.95, 1.39, 2.3);
        }
        if (tick > 380) throw new IllegalStateException("Armor timeout stars=" + stars + " open=" + opened
                + " ward=" + ward + " salvo=" + salvo + " frames=" + frames);
        if (ArmorGear.count(mc.player) != 4 || (!aimed && mc.player.distanceToSqr(CENTER) > .05) || mc.screen != null) return false;
        if (!ready) {
            CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), true, mc.level.registryAccess());
            var loot = List.copyOf(TwfFinalBoss.TAB.get().getDisplayItems());
            if (loot.size() != 10) throw new IllegalStateException("relic tab");
            var tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB
                    .get(CreativeModeTabs.COMBAT.location()).getDisplayItems();
            for (var slot : SLOTS) {
                var item = ArmorGear.item(slot);
                if (!loot.get(6 + SLOTS.indexOf(slot)).is(item)) throw new IllegalStateException("loot order " + slot);
                if (tab.stream().noneMatch(s -> s.is(item))) throw new IllegalStateException("tab missing " + slot);
                if (mc.getItemRenderer().getModel(new ItemStack(item), mc.level, mc.player, 0) ==
                        mc.getModelManager().getMissingModel()) throw new IllegalStateException("icon " + slot);
            }
            if (mc.player.getAbilities().mayfly) throw new IllegalStateException("flight granted");
            ready = true;
        }
        if (!normalShot || tick < 55) return false;
        if (stars < 3 && opened == 0 && pressed == 0 && tick - fired >= 26) {
            fired = tick;
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.execute(() -> shoot(server.getPlayerList().getPlayer(id), false));
        }
        if (stars == 3 && !rear) {
            offset = new Vec3(1.32, 1.57, -2.72);
        } else if (stars == 3 && pressed == 0 && !hudShot) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.hideGui = false;
            mc.options.particles().set(ParticleStatus.MINIMAL);
            offset = null;
        } else if (hudShot && pressed == 0) {
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.particles().set(ParticleStatus.ALL);
            offset = new Vec3(.62, 1.85, 5.15);
            pressed = tick;
            ArmorKeys.GUARD.setDown(true);
            KeyMapping.click(ArmorKeys.GUARD.getKey());
        }
        if (opened > 0 && salvo == 0) {
            int age = tick - opened;
            // Repeated clicks while held must not launch the salvo.
            if (age < 16) KeyMapping.click(ArmorKeys.GUARD.getKey());
            else ArmorKeys.GUARD.setDown(false);
            if (age >= 23 && wingShot && !lowShot) mc.options.particles().set(ParticleStatus.MINIMAL);
            if (MESH && age == 30) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                offset = null;
                var server = mc.getSingleplayerServer();
                var id = mc.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    var attacker = EntityType.PILLAGER.create(player.serverLevel());
                    attacker.setPos(CENTER.add(0, 0, -1.5));
                    player.hurt(player.damageSources().mobAttack(attacker), 22);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.hurtMarked = true;
                });
            }
            if (age >= (MESH ? 48 : 33) && lowShot) {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                mc.options.hideGui = true;
                mc.options.particles().set(MESH ? ParticleStatus.MINIMAL : ParticleStatus.ALL);
                offset = new Vec3(2.2, 13.9, 6.35);
                if (!MESH && age == 36) KeyMapping.click(ArmorKeys.GUARD.getKey());
            }
        }
        if (salvo == 0 || tick - salvo < 16) return false;
        boolean onTime = MESH ? breakShot && salvo-opened >= 56 && salvo-opened <= 65 : salvo-opened >= 36 && salvo-opened < 60;
        if (!spent || !released || !onTime || ward != 600 || !lowShot || frames == 0)
            throw new IllegalStateException("missing guard, release or rendered frame at " + (salvo-opened));
        if (!aimed) {
            aimed = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.hideGui = false;
            mc.options.particles().set(ParticleStatus.MINIMAL);
            offset = null;
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.execute(() -> shoot(server.getPlayerList().getPlayer(id), true));
        }
        if (!warningShot) return false;
        ready = false;
        offset = null;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        LogUtils.getLogger().info("Armor client check passed: creative tab, icons, survival, 3 grazes, HUD, ward, {} release, low warning, {} salvo frames",
                MESH ? "broken + automatic" : "early", frames);
        return true;
    }

    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (offset == null) return;
        try {
            if (position == null) {
                position = Camera.class.getDeclaredMethod("setPosition", Vec3.class);
                position.setAccessible(true);
                rotation = Camera.class.getDeclaredMethod("setRotation", float.class, float.class);
                rotation.setAccessible(true);
            }
            Vec3 d = new Vec3(0, 1.02, 0).subtract(offset);
            event.setYaw((float)Math.toDegrees(Math.atan2(-d.x, d.z)));
            event.setPitch((float)-Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
            position.invoke(event.getCamera(), CENTER.add(offset));
            rotation.invoke(event.getCamera(), event.getYaw(), event.getPitch());
        } catch (ReflectiveOperationException ex) { error = ex.toString(); }
    }

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event) {
        if (!ready || tick < 48 || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        String name;
        if (!normalShot) { name = "armor"; normalShot = true; }
        else if (MESH && broken && !breakShot && offset == null) { name = "break-low"; breakShot = true; }
        else if (aimed && warning && !warningShot) { name = "warning-low"; warningShot = true; }
        else if (offset != null && offset.z < 0 && !rear) { name = "cape"; rear = true; }
        else if (offset == null && !hudShot) { name = "stars-low"; hudShot = true; }
        else if (opened > 0 && tick-opened >= 15 && !wingShot) { name = "wings"; wingShot = true; }
        else if (opened > 0 && tick-opened >= 27 && !lowShot) { name = "wings-low"; lowShot = true; }
        else if (salvo > 0 && tick-salvo >= 2 && tick-salvo <= 9 && tick-salvo > lastFrame) {
            lastFrame = tick-salvo;
            frames++;
            name = "salvo-" + lastFrame;
        } else return;
        try (var picture = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            var dir = Files.createDirectories(mc.gameDirectory.toPath().resolve(MESH ? "armor-mesh" : "armor-captures"));
            picture.writeToFile(dir.resolve(name + ".png").toFile());
        } catch (IOException ex) { error = ex.toString(); }
    }
}
