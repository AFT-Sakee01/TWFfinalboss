package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import dev.twf.finalboss.TwfFinalBoss;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import static net.minecraft.world.InteractionHand.MAIN_HAND;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class EchoRangeTests {
    private static final class Archer extends FakePlayer {
        int hits;
        boolean creative;
        Archer(GameTestHelper h,String name,Vec3 feet) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(feet);
            setOnGround(true);
        }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean hurt(DamageSource source,float damage) { hits++; return true; }
    }

    private static ApocalypseKnight target(GameTestHelper h,Vec3 c,Archer p,boolean practice) {
        var boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
        boss.prepare(new TowerArena(h.getLevel(),c,10,practice),practice?0:200);
        if (practice) boss.range=new RangeSession(boss,p);
        h.assertTrue(boss.join(p),"Could not join echo test");
        boss.countdown=0;
        return boss;
    }

    private static void step(ApocalypseKnight boss,int ticks) {
        for (int i=0;i<ticks;i++) {
            boss.tickCount++;
            boss.tick();
        }
    }

    @GameTest(template="arena",batch="knight_range")
    public static void localEchoWaves(GameTestHelper h) {
        var c=h.absoluteVec(new Vec3(12.5,1,12.5));
        // Guarantee walkable exits. Otherwise the sealed-cave shelter could protect the stationary target.
        for (int x=6;x<=18;x++) for (int z=9;z<=21;z++) h.setBlock(x,0,z,Blocks.STONE);
        var trainee=new Archer(h,"RangeEcho",c.add(0,0,3));
        var bystander=new Archer(h,"EchoVisitor",trainee.position());
        var boss=target(h,c,trainee,true);
        try {
            for (var pattern:EchoPattern.values()) {
                int id=200+pattern.ordinal();
                trainee.creative=id%2==0;
                h.assertTrue(boss.range.play(trainee,id,false)==1,"Unknown drill "+id);
                step(boss,31);
                h.assertTrue(boss.cast instanceof EchoCast && boss.cast.id==id && !EchoCast.busy(h.getLevel()),
                        "Incorrect cast or level reservation for "+pattern);
                h.assertTrue(Fx.take(trainee).paths().stream().anyMatch(path->path.kind()==Fx.Cue.RIFT),
                        "Missing knight portal for "+pattern);
                step(boss,4);
                Vec3 source=boss.origin(), localGate=trainee.position().add(0,5.25,0);
                step(boss,5);
                var opening=Fx.take(trainee);
                h.assertTrue(opening.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.ECHO && s.width()==60)
                        && opening.paths().stream().noneMatch(q->q.kind()==Fx.Cue.ARC),"Missing lock or early launch "+pattern);
                step(boss,1);
                var shot=Fx.take(trainee);
                h.assertTrue(shot.paths().stream().anyMatch(q->q.kind()==Fx.Cue.ARC && q.duration()==12
                        && (q.from().distanceToSqr(source)<.001 || q.from().distanceToSqr(localGate)<.001)),
                        "First rehearsal shot missed its socket or tick ten "+pattern);
                step(boss,41); // End of the first live wave, visual frame 117.
                h.assertTrue(boss.range.stats(trainee,false).taken()==1 && trainee.hits==0,
                        "First wave should score one simulated hit for "+pattern);
                var stray=Fx.take(bystander);
                h.assertTrue(stray.shapes().isEmpty() && stray.paths().isEmpty() && bystander.hits==0,
                        "Bystander touched by "+pattern);
            }
        } finally {
            boss.discard();
            Fx.take(trainee);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_range")
    public static void echoOpeningThrowKeepsRealTime(GameTestHelper h) {
        var c=h.absoluteVec(new Vec3(12.5,1,12.5));
        var p=new Archer(h,"OpeningThrow",c.add(0,0,3));
        var boss=target(h,c,p,true);
        try {
            boss.range.play(p,200,false);
            step(boss,31);
            p.lookAt(Anchor.EYES,boss.getBoundingBox().getCenter());
            EchoCast.practiceThrow(p);
            step(boss,4);
            h.assertTrue(boss.cast instanceof EchoCast && !boss.broken(),"Trophy skipped the flight during sky formation");
            step(boss,8);
            h.assertTrue(boss.cast==null && boss.broken(),"Opening trophy was lost to the compressed clock");
        } finally {
            boss.discard();
            Fx.take(p);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_range")
    public static void echoInterruptIsolation(GameTestHelper h) {
        var c=h.absoluteVec(new Vec3(12.5,1,12.5));
        var trainee=new Archer(h,"TrainingThrow",c.add(0,0,3));
        var fighter=new Archer(h,"RealThrow",trainee.position());
        var boss=target(h,c,trainee,true);
        var real=target(h,c,fighter,false);
        try {
            boss.range.play(trainee,200,false);
            step(boss,31);
            step(real,1);
            h.assertTrue(real.cast instanceof EchoCast && EchoCast.busy(h.getLevel()),
                    "Practice blocked the encounter in the same level");
            fighter.lookAt(Anchor.EYES,real.getBoundingBox().getCenter());
            EchoCast.practiceThrow(fighter);
            trainee.lookAt(Anchor.EYES,boss.getBoundingBox().getCenter());
            trainee.setItemInHand(MAIN_HAND,new ItemStack(Items.ARROW));
            EchoCast.practiceThrow(trainee);
            step(boss,12);
            step(real,12);
            h.assertTrue(boss.cast instanceof EchoCast && real.cast instanceof EchoCast,
                    "Accepted an empty-hand packet with a held item or outside practice");
            trainee.setItemInHand(MAIN_HAND,ItemStack.EMPTY);
            EchoCast.practiceThrow(trainee);
            step(boss,12);
            h.assertTrue(boss.broken() && trainee.getInventory().isEmpty() && EchoCast.busy(h.getLevel()),
                    "Empty-hand interrupt failed, created items or released the other encounter");
            var trophy=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(
                    "twilightforest",EchoPattern.NAGA.trophy));
            if (trophy!=null && trophy!=Items.AIR) {
                boss.range.play(trainee,200,false);
                step(boss,31);
                trainee.setItemInHand(MAIN_HAND,new ItemStack(trophy));
                h.assertTrue(EchoCast.attempt(trainee,MAIN_HAND) && trainee.getInventory().countItem(trophy)==1,
                        "Practice took a real trophy");
                boss.range.play(trainee,0,false);
                EchoThrows.returnPending(new PlayerEvent.PlayerLoggedInEvent(trainee));
                h.assertTrue(trainee.getInventory().countItem(trophy)==1,"Canceled rehearsal duplicated a trophy");
            }
            h.assertTrue(EchoCast.busy(h.getLevel()),"Stopping practice closed the real cast");
        } finally {
            boss.discard();
            real.discard();
            Fx.take(trainee);
            Fx.take(fighter);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="knight_range")
    public static void practiceFrameFlag(GameTestHelper h) {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (boolean practice:new boolean[]{false,true}) for (int tick:new int[]{0,-1,-2}) {
                var front=tick==0?new EchoFront(new Vec3(10,12,14),32,true):null;
                var frame=new EchoNetwork.Frame(EchoPattern.QUEEN,tick,null,true,front,practice);
                buf.clear();
                frame.write(buf);
                h.assertTrue(buf.readableBytes()==(front==null?5:33) && frame.equals(EchoNetwork.Frame.read(buf)),
                        "Mode bit corrupted the echo pose, shelter flag or stop packet");
            }
        } finally {
            buf.release();
        }
        h.succeed();
    }
}
