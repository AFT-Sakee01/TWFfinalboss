package dev.twf.finalboss.weapon.shield;

import dev.twf.finalboss.weapon.RelicRenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** Two depth-tested, color-only passes. All positions here are relative to the camera. */
final class MirrorLight {
    private static final class Layers extends RenderType {
        static final RenderType FACES = layer("twf_mirror_faces", false);
        static final RenderType SHINE = layer("twf_mirror_shine", true);
        static final MultiBufferSource.BufferSource SOLID = MultiBufferSource.immediate(new ByteBufferBuilder(65536));
        static final MultiBufferSource.BufferSource LIGHT = MultiBufferSource.immediate(new ByteBufferBuilder(131072));

        private Layers() {
            super("twf_mirror", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, () -> {}, () -> {});
        }

        static RenderType layer(String name, boolean additive) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536,
                    false, false, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(additive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_WRITE).setOutputState(RelicRenderTarget.INSTANCE)
                            .createCompositeState(false));
        }
    }

    private final VertexConsumer face, glow;
    private final Matrix4f matrix;
    final Vec3 eye, look, left, up;
    final boolean sparse;

    MirrorLight(Camera camera, PoseStack pose, boolean sparse) {
        this(camera, pose, sparse, Layers.SOLID.getBuffer(Layers.FACES), Layers.LIGHT.getBuffer(Layers.SHINE));
    }

    MirrorLight(Camera camera, PoseStack pose, boolean sparse, VertexConsumer faces, VertexConsumer shine) {
        face = faces;
        glow = shine;
        this.sparse = sparse;
        eye = camera.getPosition();
        look = new Vec3(camera.getLookVector());
        left = new Vec3(camera.getLeftVector());
        up = new Vec3(camera.getUpVector());
        matrix = pose.last().pose();
    }

    void finish() {
        Layers.SOLID.endBatch(Layers.FACES);
        Layers.LIGHT.endBatch(Layers.SHINE);
    }

    double visibility(Vec3 p) {
        double d = p.length();
        if (d >= 48 || p.dot(look) < .18) return 0;
        return min(1, (48 - d) / 12) * min(1, max(0, (d - .76) / 1.3));
    }

    private void vertex(VertexConsumer out, Vec3 p, int rgb, double alpha) {
        out.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z)
                .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int) (255 * min(1, max(0, alpha))));
    }

    void facet(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, double alpha) {
        vertex(face, a, rgb, alpha);
        vertex(face, b, rgb, alpha);
        vertex(face, c, rgb, alpha);
        vertex(face, d, rgb, alpha);
    }

    // An emissive ridge with a zero-alpha edge on each side. Width and brightness taper independently.
    private void strip(Vec3 a, Vec3 b, Vec3 edgeA, Vec3 edgeB, int color, double start, double end) {
        vertex(glow, a, color, start);
        vertex(glow, b, color, end);
        vertex(glow, b.add(edgeB), color, 0);
        vertex(glow, a.add(edgeA), color, 0);
        vertex(glow, a, color, start);
        vertex(glow, b, color, end);
        vertex(glow, b.subtract(edgeB), color, 0);
        vertex(glow, a.subtract(edgeA), color, 0);
    }

    void beam(Vec3 a, Vec3 b, double width, int color, double strength) {
        taper(a, b, width, width, color, strength, strength);
    }

    void taper(Vec3 a, Vec3 b, double w1, double w2, int color, double start, double end) {
        if (max(start, end) < .005 || a.dot(look) < .12 || b.dot(look) < .12) return;
        Vec3 side = a.cross(b);
        if (side.lengthSqr() < 1e-10) return;
        side = side.normalize();
        Vec3 s = side.scale(min(w1, a.length() * .055));
        Vec3 t = side.scale(min(w2, b.length() * .055));
        strip(a, b, s, t, color, start * .43, end * .43);
        strip(a, b, s.scale(.25), t.scale(.25), 0xf3fcff, start, end);
    }

    void halo(Vec3 p, double radius, int color, double alpha) {
        double r = min(radius, p.length() * .13);
        if (alpha <= .004 || p.dot(look) < .25 || r < .005) return;
        Vec3 prev = p.add(left.scale(r));
        for (int i = 1; i <= 8; i++) {
            double a = PI * i / 4;
            Vec3 next = p.add(left.scale(cos(a) * r)).add(up.scale(sin(a) * r));
            vertex(glow, p, color, alpha);
            vertex(glow, prev, color, 0);
            vertex(glow, next, color, 0);
            vertex(glow, p, color, alpha);
            prev = next;
        }
    }

    void cross(Vec3 p, double radius, int color, double alpha) {
        double size = min(radius, p.length() * .072);
        halo(p, radius * 1.65, color, alpha * .65);
        halo(p, radius * .43, 0xf5ffff, alpha);
        Vec3 x = left.scale(size), y = up.scale(size);
        beam(p.subtract(x), p.add(x), size * .19, color, alpha);
        beam(p.subtract(y), p.add(y), size * .19, color, alpha);
    }
}
