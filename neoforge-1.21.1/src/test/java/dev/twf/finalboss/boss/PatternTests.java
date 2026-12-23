package dev.twf.finalboss.boss;

import static dev.twf.finalboss.boss.PatternGeometry.*;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("twffinalboss")
@PrefixGameTestTemplate(false)
public class PatternTests {
    @GameTest(template = "arena")
    public static void knightTelegraphs(GameTestHelper helper) {
        main(new String[0]);
        helper.succeed();
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Vec3 center = new Vec3(-300.5, 170, 245.5);
        for (int radius = 9; radius <= 24; radius++) {
            var lanes = gaps(radius);
            for (double cell = -radius; cell <= radius; cell += .125) {
                boolean reachable = false;
                for (double gap : lanes) {
                    require(gap - 2 >= -radius && gap + 2 <= radius, "Channel leaves the tower");
                    if (Math.abs(cell - gap) <= 5.00001) reachable = true;
                }
                require(reachable, "No reachable gap in radius " + radius);
                if (open(cell, lanes)) continue;
                boolean touched = false;
                int crossing=wallDuration(false,radius);
                for (int n = 0; n < crossing; n++) {
                    double from = (2.0 * n / crossing - 1) * radius;
                    touched |= swept(cell, from, from + 2.*radius/crossing, .5);
                }
                require(touched, "Spear swept through a player");
            }
            for (double z = -radius; z <= radius; z += .25) {
                int leg=shieldTravel(radius);
                for (int t = 0; t <= leg; t++) {
                    Vec3 out = shield(center, radius, z, t / (double)leg, false);
                    Vec3 back = shield(center, radius, z, 1 - t / (double)leg, true);
                    require(Math.abs(out.x - back.x) < 1e-6, "Shield reversed in midair");
                    require(Math.abs(back.z - center.z) <= radius + 1e-6, "Shield left the platform");
                    if (t % leg == 0) require(distance(out, back) < 1e-6, "Shield return disconnected");
                }
            }
        }

        Vec3 a = center.add(-4, 0, -4), b = center.add(4, 0, -4), c = center.add(0, 0, 4);
        require(inside(center, a, b, c) && inside(center, c, b, a), "Triangle winding");
        require(!inside(center, a, b, a.lerp(b, .5)), "Aligned spears enclosed a field");
        require(!inside(a, a, a, a), "Stacked spears created an infinite trap");
        require(segment(a.add(0, 1, .25), a, a) == .25, "Coincident pin distance");
        require(segment(b.add(3, 0, 4), a, b) == 5, "Infinite extension beyond endpoint");
        require(plunge(center.add(3, 1.25, 0),center)==32,"Round impact boundary");
        require(plunge(center.add(4,0,0),center)==0,"No instantaneous cross");
        require(plunge(center.add(2.6,0,2.6),center)==0,"No diagonal escape");
        require(Aftershock.contact(new Vec3(8,0,.92),Aftershock.CROSS,0,8),"Wave lip");
        require(!Aftershock.contact(new Vec3(8,0,.96),Aftershock.CROSS,0,8),"Wave width exceeded");
    }
}
