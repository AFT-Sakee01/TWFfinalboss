package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.twf.finalboss.TwfFinalBoss;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class FinaleComboTests {
    private static final EnumSet<Fx.Kind> ATTACKS=EnumSet.of(Fx.Kind.LAST_RIDE,Fx.Kind.SKY_BLADE,
            Fx.Kind.LAST_THREAD,Fx.Kind.SKY_SPHERE);

    // Stationary pilots expose both the full damage pressure and the per-player cooldown.
    private static final class Pilot extends FakePlayer {
        final EnumSet<Fx.Kind> seen=EnumSet.noneOf(Fx.Kind.class);
        final int[] hits=new int[3], overlaps=new int[3];
        final float[] damage=new float[3];
        final int[] exposure=new int[3];
        int peakLive, fieldPulses;
        int motifs,contacts, nextHit, peakShapes, peakPaths, peakKinds;
        float incoming;

        Pilot(GameTestHelper h,String name,Vec3 roof) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
            setPos(roof);
            setOnGround(true);
        }

        @Override public boolean hurt(DamageSource source,float amount) {
            // The final salvo and the fixed field pulse can both hit for 20.
            if(!source.scalesWithDifficulty() && amount==20) { fieldPulses++; return true; }
            contacts++;
            incoming+=amount;
            return true;
        }

        void sample(GameTestHelper h,int age) {
            var frame=Fx.take(this);
            peakShapes=Math.max(peakShapes,frame.shapes().size());
            peakPaths=Math.max(peakPaths,frame.paths().size());
            String where=getScoreboardName()+" at "+age;
            int expected=getScoreboardName().equals("FinaleLow") && age>=60 ? 1+(age-60)/20 : 0;
            h.assertTrue(fieldPulses==expected,"Incorrect field pulse count for "+where);
            // Fx.send truncates on saturation, so a capped count is already suspicious.
            h.assertTrue(peakShapes<Fx.MAX_SHAPES && peakPaths<Fx.MAX_PATHS,"Saturated finale packet for "+where);
            if(age<0) {
                h.assertTrue(contacts==0,"Hit during return for "+where);
                return;
            }
            int stage=age/200;
            var kinds=EnumSet.noneOf(Fx.Kind.class);
            // Count simultaneous dangerous bodies and strands (one per fork,
            // one per horse, one per clock hand and one connected feather trail).
            // A glowing afterimage or a winding-up attack counts as zero.
            int[] live={0};
            boolean thunder=false;
            boolean shield=false;
            for(var shape:frame.shapes()) {
                if(shape.kind()==Fx.Kind.LAST_STAND && shape.width()==age) shield=true;
                h.assertTrue(switch(shape.kind()) {
                    case RIFT_WALL,SKY_SHELL,SKY_BELT,SKY_WEAVE,OUTBOUND -> false;
                    default -> true;
                },"Legacy projectile formation leaked into the finale at "+where);
                if(shape.kind()==Fx.Kind.LAST_THREAD) {
                    motifs|=1<<LastThread.kind(shape.color());
                    LastThread.visit(shape.a(),shape.b(),shape.color(),shape.width(),(j,line,r,armed)->{
                        if(armed) live[0]++;
                    });
                }
                if(shape.kind()==Fx.Kind.SKY_BLADE && shape.width()>0) live[0]++;
                if(shape.kind()==Fx.Kind.SKY_LANCE && shape.width()>0) thunder=true;
                if(shape.kind()==Fx.Kind.LAST_RIDE && shape.width()<=42)
                    for(int j=0;j<LastRide.ranks(shape.color());j++)
                        if(shape.width()>LastRide.launch(j)) live[0]+=1+2*LastRide.flankCount(j);
                if(ATTACKS.contains(shape.kind()) && shape.kind()!=Fx.Kind.SKY_SPHERE) kinds.add(shape.kind());
                if(shape.kind()==Fx.Kind.SKY_SPHERE) seen.add(shape.kind());
            }
            if(thunder) live[0]++;
            peakLive=Math.max(peakLive,live[0]);
            exposure[stage]+=live[0];
            h.assertTrue(shield,"Missing finale frame for "+where);
            seen.addAll(kinds);
            if(kinds.size()>=2) overlaps[stage]++;
            peakKinds=Math.max(peakKinds,kinds.size());
            if(contacts==0) return;
            h.assertTrue(contacts==1 && incoming>0,"Stacked or empty damage for "+where);
            h.assertTrue(age>=nextHit,"Early damage for "+where+", protected until "+nextHit);
            // A hit at 399 still protects through 412, even when the final storm starts.
            nextHit=age+(age<400?14:9);
            hits[stage]++;
            damage[stage]+=incoming;
            contacts=0;
            incoming=0;
        }

        void verify(GameTestHelper h) {
            String name=getScoreboardName();
            LogUtils.getLogger().info("Finale {} per 10s hits={} damage={} overlapFrames={} peakKinds={} peakShapes={} peakPaths={} attacks={}",
                    name,Arrays.toString(hits),Arrays.toString(damage),Arrays.toString(overlaps),
                    peakKinds,peakShapes,peakPaths,seen);
            LogUtils.getLogger().info("Finale {} dangerous strand and body ticks={} sum={} peak={}",
                    name,Arrays.toString(exposure),Arrays.stream(exposure).sum(),peakLive);
            // Dense version measured 2134 active strand/horse ticks with a peak of 14.
            h.assertTrue(Arrays.stream(exposure).sum()<=1067 && peakLive<=7,
                    "Finale exceeded half of the original contact density");
            h.assertTrue(motifs==63,"Expected six continuous motifs, saw "+motifs);
            h.assertTrue(seen.containsAll(ATTACKS),"Incomplete finale for "+name+" saw "+seen);
            h.assertTrue(overlaps[2]>0,"No combined attacks in the final storm for "+name);
            h.assertTrue(hits[0]>0 && hits[1]>0,"Remote pilot missed an entire wave "+name);
            double earlyHits=(hits[0]+hits[1])/2., earlyDamage=(damage[0]+damage[1])/2.;
            h.assertTrue(hits[2]>=earlyHits && damage[2]>=earlyDamage
                            && (hits[2]>=1.25*earlyHits || damage[2]>=1.25*earlyDamage),
                    "Final ten seconds failed to intensify for "+name);
        }
    }

    @GameTest(template="arena",batch="castle_air")
    public static void finaleCombinesAttacksAcrossTheCastle(GameTestHelper h) {
        Vec3 roof=h.absoluteVec(new Vec3(10.5,126,10.5));
        var k=KnightRegistry.KNIGHT.get().create(h.getLevel());
        var high=new Pilot(h,"FinaleHigh",roof);
        var low=new Pilot(h,"FinaleLow",roof);
        try {
            k.prepare(new TowerArena(h.getLevel(),roof,10,true),0);
            h.assertTrue(k.join(high) && k.join(low),"Could not admit both pilots");
            k.countdown=0;
            k.rotation.enter(5);
            k.pose(roof.add(-104,45,86),roof,true);
            k.setHealth(20);
            k.fixed(high,99999);
            Vec3 upper=roof.add(-106,45,87), lower=roof.add(109,-63,-78);
            high.setPos(upper);
            low.setPos(lower);
            for(int age=-40;age<600;age++) {
                h.assertTrue(k.inFinale() && k.finaleAge()==age,"Finale clock mismatch at "+age);
                h.assertTrue(high.position().equals(upper) && low.position().equals(lower),
                        "Pilot moved out of the remote test position at "+age);
                k.tickCount++;
                k.tick();
                high.sample(h,age);
                low.sample(h,age);
            }
            high.verify(h);
            low.verify(h);
            h.assertTrue(!k.isAlive(),"Finale did not finish");
            LootChecks.chest(h,k.arena,2);
            h.assertTrue(Victory.claim(high,1)==0 && Victory.claim(low,1)==0,
                    "Shared chest also granted personal rewards");
        } finally {
            k.discard();
            LootChecks.clear(k.arena);
            Fx.take(high);
            Fx.take(low);
        }
        h.succeed();
    }
}
