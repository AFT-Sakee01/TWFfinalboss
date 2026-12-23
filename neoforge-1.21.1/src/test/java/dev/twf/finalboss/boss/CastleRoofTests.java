package dev.twf.finalboss.boss;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class CastleRoofTests {
    private static final class Walker extends FakePlayer {
        int hits;
        Walker(GameTestHelper h,Vec3 c) {
            super(h.getLevel(),new GameProfile(UUID.randomUUID(),"RoofWalker"));
            setPos(c);
            setOnGround(true);
        }
        @Override public boolean hurt(DamageSource source,float amount) { hits++; return true; }
    }

    private static final class Fight implements AutoCloseable {
        final ApocalypseKnight k;
        final Vec3 c;
        final Walker p;
        Fight(GameTestHelper h,int id,boolean seen) {
            c=h.absoluteVec(new Vec3(12.5,75,12.5));
            k=KnightRegistry.KNIGHT.get().create(h.getLevel());
            var arena=new TowerArena(h.getLevel(),c,24,false);
            arena.natural=true;
            arena.gateSeen=seen;
            k.prepare(arena,id);
            p=new Walker(h,c);
            h.assertTrue(k.join(p),"admission");
            k.countdown=0;
            k.cast=new PatternCast(k,id);
        }
        Fx.Frame tick() {
            k.tickCount++;
            k.tick();
            return Fx.take(p);
        }
        void strike(String label) {
            Sigil s=k.world().getEntitiesOfClass(Sigil.class,p.getBoundingBox().inflate(3.5)).stream()
                    .filter(e->e.isAlive() && e.getName().getString().equals(label)).findFirst().orElseThrow();
            if(!s.hurt(p.damageSources().playerAttack(p),1)) throw new AssertionError("Rejected "+label);
        }
        @Override public void close() { k.discard(); Fx.take(p); }
    }

    @GameTest(template="arena",batch="castle_roof")
    public static void gateChoiceMatchesSpearGeometry(GameTestHelper h) {
        for(boolean seen:new boolean[]{false,true}) try(var f=new Fight(h,1,seen)) {
            var k=f.k;
            for(int t=0;t<70;t++) {
                Fx.Frame frame=f.tick();
                if(t==4 && seen) {
                    f.strike("门纹 Ⅰ");
                    f.strike("门纹 Ⅱ"); // a second hit cannot change the latched choice
                }
                if(t==5) f.p.setPos(f.c.add(-4.8,0,0));
                if(t==40) {
                    var row=frame.paths().stream().filter(s->s.kind()==Fx.Cue.VOLLEY).toList();
                    h.assertTrue(row.size()==(seen?7:6),"Bad gap count "+row.size());
                    for(double x:new double[]{-4.8,0,4.8}) {
                        boolean solid=row.stream().anyMatch(s->s.from().x<f.c.x+x && s.to().x>f.c.x+x);
                        h.assertTrue(solid==(x>0 || x<0 && !seen),"Mismatched rack at "+x);
                    }
                }
            }
            h.assertTrue(k.arena.gateSeen && f.p.hits==(seen?0:1),"Wrong teaching or selected lane");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_roof")
    public static void crossOpensOncePerDirection(GameTestHelper h) {
        for(int choices=0;choices<=2;choices++) try(var f=new Fight(h,101,true)) {
            f.p.setPos(f.c.add(-.25,0,-.25));
            for(int t=0;t<2*PatternGeometry.CROSS_PASS;t++) {
                f.tick();
                if(t==12 && choices>=1 || t==12+PatternGeometry.CROSS_PASS && choices==2)
                    f.strike("门纹 Ⅱ");
            }
            h.assertTrue(f.p.hits==2-choices,"Back rank not aligned on "+choices+" passes, hits "+f.p.hits);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_roof")
    public static void threeStallsAndBellRope(GameTestHelper h) {
        try(var f=new Fight(h,18,true)) {
            int charges=0;
            for(int t=0;t<=PatternGeometry.RIDER_IMPACT;t++) {
                var frame=f.tick();
                if(t==0) for(int i=1;i<=3;i++) {
                    Vec3 site=f.k.site(i);
                    h.assertTrue(frame.paths().stream().anyMatch(s->s.kind()==Fx.Cue.STAMP
                            && PatternGeometry.distance(site,s.from())<.01),"Empty cage "+i);
                }
                charges+=frame.paths().stream().filter(s->s.kind()==Fx.Cue.HORSE).count();
                if(t==PatternGeometry.RIDER_RISE)
                    h.assertTrue(frame.paths().stream().anyMatch(s->s.kind()==Fx.Cue.DRAW
                            && PatternGeometry.distance(f.k.site(4),s.from())<2 && s.to().y>s.from().y+10),"Missing rope");
            }
            h.assertTrue(charges==3 && f.k.broken() && f.k.recovery==140,"Changed fourth impact");
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_roof")
    public static void repairedLockRecallsTheMissingHorse(GameTestHelper h) {
        try(var f=new Fight(h,18,true)) {
            Walker relay=new Walker(h,f.c);
            f.k.countdown=1;
            h.assertTrue(f.k.join(relay),"relay admission");
            f.k.countdown=0;
            f.k.cast=new CoopCast(f.k,18);
            int returns=0;
            for(int n=-CoopRules.prep(18);n<=200;n++) {
                int before=f.k.siteOf(relay);
                var frame=f.tick();
                Fx.take(relay);
                if(f.k.siteOf(relay)!=before) relay.setPos(f.k.site(f.k.siteOf(relay)));
                if(n==5) f.k.cast.strike(relay,51);
                if(n==85) f.k.cast.strike(relay,53);
                if(n==125) f.k.cast.strike(relay,54);
                if(n==154) {
                    f.k.cast.strike(f.p,55);
                    relay.setShiftKeyDown(true);
                }
                if(n==174) f.k.cast.strike(relay,56);
                for(var cue:frame.paths()) if(cue.kind()==Fx.Cue.DRAW && cue.color()==0x62ffbd) {
                    int slot=switch(n) { case 30->1; case 110->3; case 126->2; default->-1; };
                    h.assertTrue(slot>0 && PatternGeometry.distance(cue.to(),f.k.site(slot))<.02,
                            "Wrong recall at "+n);
                    returns++;
                }
            }
            h.assertTrue(returns==3 && f.k.broken() && f.k.recovery==140,"Lost lock, recall or punishment");
            Fx.take(relay);
        }
        h.succeed();
    }

    @GameTest(template="arena",batch="castle_roof")
    public static void hollowRuneReturnsAndLampPulls(GameTestHelper h) {
        try(var f=new Fight(h,12,true)) {
            for(int t=0;t<=130;t++) {
                if(t==22) f.p.setPos(f.k.position());
                var frame=f.tick();
                if(t==12 || t==40) {
                    boolean inward=t==40;
                    h.assertTrue(frame.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.LINE && s.color()==0x59cdff
                            && (s.a().distanceTo(f.k.position())>s.b().distanceTo(f.k.position()))==inward),
                            "Wrong blue rune heading at "+t);
                }
            }
            h.assertTrue(f.p.hits==1 && f.k.recovery==40,"Changed hollow timing");
        }
        var lamp=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("twilightforest","lamp_of_cinders"));
        if(lamp!=null && lamp!=net.minecraft.world.item.Items.AIR) try(var f=new Fight(h,16,true)) {
            f.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(lamp));
            f.p.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
            for(int t=0;t<=11;t++) f.tick();
            h.assertTrue(!f.k.broken() && f.k.getXRot()>20,"Lamp must expose, not grant immediate stagger");
            f.strike("击断马衔扣");
            f.tick();
            h.assertTrue(f.p.hits==0 && f.k.broken() && f.k.recovery==100,"Missing inverse burn pull");
        }
        h.succeed();
    }
}
