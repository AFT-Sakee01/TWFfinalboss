package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.EncounterTests.expectedDamage;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public final class WideRangedTests {
    @GameTest(template="arena",batch="knight_range")
    public static void farCornerAndFullWidthShards(GameTestHelper h) {
        check(h,16,16.1,35);
        check(h,24,24.49,54);
        h.succeed();
    }

    private static void check(GameTestHelper h,int radius,double edge,int travel) {
        int lanes=RangedCast.starLanes(radius);
        h.assertTrue(Math.abs(RangedCast.starAngle(1,0,radius)-2*Math.PI/19)<1e-10,
                "Star salvo rotation still at half speed");
        // Exercise every lane and wave. No empty angular corridor may remain at the
        // largest orbit of a playable corner, including immediately after angle wrap.
        double[] angles=new double[RangedCast.STAR_WAVES*lanes];
        for(int wave=0;wave<RangedCast.STAR_WAVES;wave++) for(int lane=0;lane<lanes;lane++)
            angles[wave*lanes+lane]=RangedCast.starAngle(wave,lane,radius)%(2*Math.PI);
        java.util.Arrays.sort(angles);
        for(int i=0;i<angles.length;i++) {
            double next=i+1==angles.length?angles[0]+2*Math.PI:angles[i+1];
            h.assertTrue(Math.sqrt(2)*edge*Math.sin((next-angles[i])*.5)<.55,
                    "Uncovered angle at radius "+radius+" after "+angles[i]);
        }
        var c=h.absoluteVec(new Vec3(12.5,45,12.5));
        var p=new FakePlayer(h.getLevel(),new GameProfile(UUID.randomUUID(),"FarRanger")) {};
        var boss=KnightRegistry.KNIGHT.get().create(h.getLevel());
        boss.prepare(new TowerArena(h.getLevel(),c,radius,true),0);
        var range=boss.range=new RangeSession(boss,p);
        boss.countdown=0;
        p.setPos(c);
        p.setOnGround(true);
        try {
            h.assertTrue(boss.join(p),"Admission failed");
            for(int id=301;id<=306;id++) {
                range.play(p,id,false);
                p.setPos(c.add(edge,0,edge));
                for(int t=-30;t<260;t++) {
                    boss.tickCount++;
                    boss.tick();
                    Fx.take(p);
                    if(t>=0 && boss.cast==null) break;
                }
                int cap=new int[]{16,12,40,40,42,120}[id-301];
                float damage=range.stats(p,false).loss();
                h.assertTrue(damage>0 && damage<=expectedDamage(cap) && boss.cast==null,"Wide corner "+id+" damage "+damage);
            }
            range.play(p,306,false);
            p.setPos(c.add(edge,0,0));
            float before=0;
            int impact=33+travel;
            for(int t=-30;t<=impact;t++) {
                if(t==1) p.setPos(c.add(-edge,0,0));
                boss.tickCount++;
                boss.tick();
                var frame=Fx.take(p);
                if(t==impact-1) before=range.stats(p,false).loss();
                if(t==impact) h.assertTrue(frame.shapes().stream().anyMatch(s->s.kind()==Fx.Kind.FAN && s.width()==travel)
                        && range.stats(p,false).loss()==before+expectedDamage(16),"Shard did not cross the deck with its visual");
            }
        } finally {
            boss.discard();
            Fx.take(p);
        }
    }
}
