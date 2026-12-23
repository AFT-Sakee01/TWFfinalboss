package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class EchoGameTests {
    @GameTest(template="arena")
    public static void echoProjectionClock(GameTestHelper h) {
        for(boolean finale:new boolean[]{false,true}) {
            int shot=finale?10:20, last=finale?112:122;
            h.assertTrue(EchoCast.frame(0,finale)==0 && EchoCast.frame(finale?3:12,finale)==60,
                    "Skipped opening or tracking lock");
            h.assertTrue(EchoCast.frame(shot-6,finale)==70 && EchoCast.frame(shot,finale)==76,
                    "Missed echo source capture or opening ARC");
            for(int age=shot-6;age<last;age++) {
                int now=EchoCast.frame(age,finale);
                h.assertTrue(EchoCast.frame(age+1,finale)==now+1,"Skipped a live echo frame "+now);
            }
            h.assertTrue(EchoCast.frame(last,finale)==EchoPattern.END,"Incorrect echo expiry");
        }
        h.succeed();
    }

    @GameTest(template="arena")
    public static void echoPaths(GameTestHelper h) {
        double[][] routes = {{0,-4,0,4},{0,-3.5,3.5,-3.5},{4.6,0,0,0},{3.25,0,0,0},
                {0,4.5,4.5,4.5},{3.2,3.2,-3.2,3.2},{0,4,4,0},{-3.6,0,-3.6,3.6}};
        for (EchoPattern pattern : EchoPattern.values()) {
            for (int wave=0;wave<2;wave++) {
                var warning=pattern.shapes(wave,-1);
                double[] route=routes[pattern.ordinal()];
                boolean stationaryHit=false;
                for (int age=0;age<18;age++) {
                    for (var shape : pattern.shapes(wave,age)) {
                        stationaryHit |= shape.contains(0,0);
                        h.assertTrue(!shape.contains(route[2*wave],route[2*wave+1]),pattern+" safe path clipped");
                        for (int i=-10;i<=10;i++) for (int j=-10;j<=10;j++) {
                            if (!shape.contains(i,j)) continue;
                            boolean marked=false;
                            for (var preview : warning) marked |= preview.contains(i,j);
                            h.assertTrue(marked,pattern+" hit outside telegraph");
                        }
                    }
                }
                h.assertTrue(wave==1 || stationaryHit,pattern+" missed a stationary player");
                h.assertTrue(pattern.shapes(wave,18).isEmpty(),pattern+" damaged after recovery");
            }
        }
        for (var pat : new EchoPattern[]{EchoPattern.NAGA, EchoPattern.LICH, EchoPattern.PHANTOM,
                EchoPattern.MINO, EchoPattern.QUEEN}) {
            int last=pat==EchoPattern.QUEEN?7:8;
            h.assertTrue(!pat.shapes(1,last).isEmpty() && pat.shapes(1,last+1).isEmpty(),
                    pat+" has incorrect travel time");
        }
        for(int step=0;step<9;step++) {
            var lane=(EchoPattern.Lane)EchoPattern.LICH.shapes(0,step).get(0);
            h.assertTrue(lane.x()==-9+step*2 && lane.toX()==lane.x()+2, "Lich skipped part of its path");
        }
        h.succeed();
    }

    private static FakePlayer player(GameTestHelper h,String name) {
        var p=new FakePlayer(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
        p.setPos(h.absoluteVec(new Vec3(7.5,1,9.5)));
        p.setOnGround(true);
        return p;
    }

    private static Item item(EchoPattern echo) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("twilightforest",echo.trophy));
    }

    private static boolean use(FakePlayer p) {
        return NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p,MAIN_HAND)).isCanceled();
    }

    @GameTest(template="arena")
    public static void echoInterrupt(GameTestHelper h) {
        var world=h.getLevel();
        var knight=KnightRegistry.KNIGHT.get().create(world);
        var p=player(h,"EchoCaster");
        var other=player(h,"EchoPartner");
        knight.prepare(new TowerArena(world,h.absoluteVec(new Vec3(7.5,1,7.5)),9,false),200);
        try {
            knight.join(p);
            knight.join(other);
            knight.countdown=0;
            knight.tick();
            h.assertTrue(EchoCast.busy(world) && knight.cast instanceof EchoCast,"Missing dimension reservation");
            p.setItemInHand(MAIN_HAND,new ItemStack(Items.ARROW));
            h.assertTrue(!use(p) && !p.getMainHandItem().isEmpty(),"Intercepted normal item");
            if (!ModList.get().isLoaded("twilightforest")) {
                for (int n=0;n<122;n++) knight.tick();
                h.assertTrue(knight.recovery==80 && !knight.broken() && !EchoCast.busy(world),"Natural expiry");
            } else {
                for (var skill: EchoPattern.values())
                    h.assertTrue(item(skill)!=null && EchoThrows.trophy(new ItemStack(item(skill))),"Missing "+skill.trophy);
                p.setItemInHand(MAIN_HAND,new ItemStack(item(EchoPattern.LICH)));
                h.assertTrue(use(p) && !p.getMainHandItem().isEmpty(),"Wrong item was consumed or placed");
                for (int n=0;n<4;n++) knight.tick();
                Item trophy=item(EchoPattern.NAGA);
                p.setItemInHand(MAIN_HAND,new ItemStack(trophy));
                p.setXRot(30);
                h.assertTrue(use(p) && p.getMainHandItem().isEmpty(),"Throw did not charge at launch");
                for (int n=0;n<11;n++) knight.tick();
                h.assertTrue(EchoCast.busy(world) && p.getMainHandItem().isEmpty(),"Miss was refunded or interrupted");
                float health=knight.getHealth();
                for (var player : new FakePlayer[]{p,other}) {
                    player.lookAt(Anchor.EYES,knight.getBoundingBox().getCenter());
                    player.setItemInHand(MAIN_HAND,new ItemStack(trophy));
                    h.assertTrue(use(player) && player.getMainHandItem().isEmpty(),"Simultaneous throw not accepted");
                }
                for (int n=0;n<11 && knight.cast!=null;n++) knight.tick();
                h.assertTrue(knight.recovery==120 && knight.broken() && !EchoCast.busy(world),"Missing broken recovery");
                h.assertTrue(health==knight.getHealth(),"Trophy damaged the knight");
                // FakePlayer is absent from PlayerList: exercise the offline refund path twice.
                for (int n=0;n<2;n++) EchoThrows.returnPending(new PlayerEvent.PlayerLoggedInEvent(other));
                h.assertTrue(other.getInventory().countItem(trophy)==1 && p.getInventory().countItem(trophy)==0,
                        "Expected exactly one refund to the later thrower");
                h.assertTrue(!use(other),"Trophy still intercepted after recovery");
                var rift=new EchoThrows();
                knight.pose(knight.center().add(0,9,0),p.position(),true);
                p.setItemInHand(MAIN_HAND,new ItemStack(trophy));
                p.setYRot(90);
                p.setXRot(-11);
                rift.launch(p,MAIN_HAND,knight,EchoPattern.NAGA,p.getLookAngle(),0);
                boolean hit=false;
                for (int n=1;n<=10;n++) hit|=rift.advance(knight,n);
                h.assertTrue(hit,"Projected ray missed the real hitbox");
            }
        } finally {
            knight.discard();
        }
        h.assertTrue(!EchoCast.busy(world),"Leaked echo owner");
        h.succeed();
    }
}
