package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwfFinalBoss.ID)
@PrefixGameTestTemplate(false)
public final class PrismTests {
    @GameTest(template="arena",batch="castle_range")
    public static void prismLocksAndEscape(GameTestHelper h) {
        Vec3 c=new Vec3(-341.5,165,247.5), eye=c.add(-12,15,20);
        for (int r:new int[]{9,10,16,24}) for (boolean second:new boolean[]{false,true}) {
            for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) {
                Vec3 lock=c.add(x*(r+.49),0,z*(r+.49));
                var p=PrismCast.route(c,lock,r,second);
                var visual=PrismCast.route(c.subtract(eye),lock.subtract(eye),r,second);
                h.assertTrue(PrismCast.intersects(lock,p,second),"Missed prism lock "+lock);
                for (int i=0;i<p.length;i++)
                    h.assertTrue(visual[i].distanceToSqr(p[i].subtract(eye))<1e-8,"Prism preview diverged");
            }
        }
        Vec3 step=c.add(1.6,0,0), reply=c.add(.6,0,-1.8);
        var first=PrismCast.route(c,c,24,false);
        var second=PrismCast.route(c,step,24,true);
        h.assertTrue(!PrismCast.intersects(step,first,false) && PrismCast.intersects(step,second,true)
                && !PrismCast.intersects(reply,second,true),"No safe sidestep between prism beats");
        h.succeed();
    }
}
