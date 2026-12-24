package dev.twf.finalboss.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twf.finalboss.boss.armor.fx.ArmorCanvas;
import dev.twf.finalboss.client.RenderCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/** One independent pass, never nested in KnightClient's shared GPU instance batch. */
public final class ArmorVisualPass implements ArmorCanvas, AutoCloseable {
    private static final RenderType TYPE = RenderType.debugQuads();
    private static final QuadBatches PAGES = new QuadBatches(TYPE);
    private final boolean portable = RenderCompat.portable();
    private final KnightClient.Mesh mesh;
    private final Radiance glow;

    public ArmorVisualPass(Camera camera, PoseStack pose) {
        mesh = portable ? new KnightClient.Mesh(pose, PAGES)
                : new KnightClient.Mesh(pose, Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(TYPE));
        glow = new Radiance(camera, pose);
    }

    public int sparkBudget() { return KnightVisuals.SPARKS.get(); }
    public void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) { mesh.quad(a, b, c, d, color); }
    public void beam(Vec3 a, Vec3 b, double w, int c, double power) { glow.beam(a, b, w, c, power); }
    public void stroke(Vec3 a, Vec3 b, Vec3 ea, Vec3 eb, int ca, int cb, double p, double q) {
        glow.stroke(a, b, ea, eb, ca, cb, p, q);
    }
    public void star(Vec3 p, double r, int c, double power) { glow.star(p, r, c, power); }
    public void disc(Vec3 p, double r, int c, double power) { glow.disc(p, r, c, power); }
    public void pool(Vec3 p, double r, int c, double power) { glow.pool(p, r, c, power); }
    public void ring(Vec3 p, double r, double w, int c, double power) { glow.ring(p, r, w, c, power); }

    @Override public void close() {
        if (portable) PAGES.finish();
        else Minecraft.getInstance().renderBuffers().bufferSource().endBatch(TYPE);
        glow.finish();
    }
}
