package dev.twf.finalboss.weapon.bell;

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

/** Camera-relative geometry. Two batches for all bells, with depth testing and no depth writes. */
final class BellLight {
    static final int ICE = 0x64ddff, HOT = 0xebfdff, BLUE = 0x4578ff, IRIS = 0xa967ff;
    static final int GOLD = 0xffb638, SUN = 0xfff2ab, BRONZE = 0xda7635;
    static final Vec3 UP = new Vec3(0, 1, 0), X = new Vec3(1, 0, 0), Z = new Vec3(0, 0, 1);
    private static final class Layers extends RenderType {
        private Layers() {
            super("bell_light", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, () -> {}, () -> {});
        }
        static final RenderType HULL = layer("bell_body", false);
        static final RenderType LIGHT = layer("bell_light", true);

        private static RenderType layer(String name, boolean additive) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, !additive, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(additive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setOutputState(RelicRenderTarget.INSTANCE).setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        }
    }

    private static final MultiBufferSource.BufferSource FACES = MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    private static final MultiBufferSource.BufferSource GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(131072));
    private final VertexConsumer body = FACES.getBuffer(Layers.HULL), glow = GLOW.getBuffer(Layers.LIGHT);
    private final Matrix4f matrix;
    final Vec3 eye, left, up, look;
    final boolean simple;

    BellLight(Camera camera, PoseStack pose, boolean simple) {
        matrix = new Matrix4f(pose.last().pose());
        eye = camera.getPosition();
        left = new Vec3(camera.getLeftVector());
        up = new Vec3(camera.getUpVector());
        look = new Vec3(camera.getLookVector());
        this.simple = simple;
    }

    void flush() {
        FACES.endBatch(Layers.HULL);
        GLOW.endBatch(Layers.LIGHT);
    }

    static double clamp(double a) {
        return min(1, max(0, a));
    }

    private void vertex(VertexConsumer out, Vec3 p, int color, double alpha) {
        out.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z)
                .setColor(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (255 * clamp(alpha)));
    }

    void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double power) {
        if (power < .005) return;
        vertex(body, a, color, power);
        vertex(body, b, color, power);
        vertex(body, c, color, power);
        vertex(body, d, color, power);
    }

    // Each side of the centerline falls to zero at its edge. Endpoints may taper independently.
    void ribbon(Vec3 a, Vec3 b, Vec3 sideA, Vec3 sideB, int color, double powerA, double powerB) {
        if (max(powerA, powerB) < .006 || (a.dot(look) < 0 && b.dot(look) < 0)) return;
        for (int sign = -1; sign <= 1; sign += 2) {
            vertex(glow, a, color, powerA);
            vertex(glow, b, color, powerB);
            vertex(glow, b.add(sideB.scale(sign)), color, 0);
            vertex(glow, a.add(sideA.scale(sign)), color, 0);
        }
    }

    void beam(Vec3 a, Vec3 b, double width, int color, double power) {
        if (power < .006 || width < .001) return;
        Vec3 normal = b.subtract(a).cross(a).normalize();
        if (normal.lengthSqr() < .1) normal = left;
        double distance = min(a.length(), b.length());
        double alpha = power * clamp((distance - .16) / .8);
        Vec3 rim = normal.scale(min(distance * .09, width));
        Vec3 core = rim.scale(.29);
        ribbon(a, b, core, core, color, alpha, alpha);
        ribbon(a, b, rim, rim, color, alpha * .36, alpha * .36);
    }

    void disc(Vec3 p, double radius, int color, double power) {
        halo(p, left, up, radius, color, power);
    }

    void pool(Vec3 p, double radius, int color, double power) {
        halo(p, X, Z, radius, color, power);
    }

    private void halo(Vec3 p, Vec3 u, Vec3 v, double size, int color, double power) {
        if (p.dot(look) < .18 || power < .008) return;
        double r = min(size, p.length() * .26);
        double alpha = power * clamp((p.length() - .4) / 1.35);
        for (int i = 0; i < 2; i++) {
            Vec3 x = u.scale(r), y = v.scale(r);
            for (int j = 0; j < 4; j++) {
                Vec3 a = j < 2 ? x : x.reverse(), b = (j == 0 || j == 3) ? y : y.reverse();
                vertex(glow, p, color, alpha * (i == 0 ? .48 : .84));
                vertex(glow, p.add(a), color, 0);
                vertex(glow, p.add(a.add(b).scale(.7071)), color, 0);
                vertex(glow, p.add(b), color, 0);
            }
            r *= .41;
        }
    }

    void star(Vec3 p, double size, int color, double power) {
        double r = min(size, p.length() * .09);
        if (r < .01 || power < .006) return;
        disc(p, r * 2.2, color, power * .63);
        Vec3 a = left.scale(r), b = up.scale(r * .84);
        beam(p.subtract(a), p.add(a), r * .20, color, power);
        beam(p.subtract(b), p.add(b), r * .14, HOT, power);
    }

    void arc(Vec3 p, Vec3 x, Vec3 y, double radius, double start, double sweep,
             double width, int rgb, double alpha, int steps) {
        Vec3 last = null;
        for (int i = 0; i <= steps; i++) {
            double a = start + sweep * i / steps;
            Vec3 q = p.add(x.scale(radius * cos(a))).add(y.scale(radius * sin(a)));
            if (last != null) beam(last, q, width, rgb, alpha);
            last = q;
        }
    }

    // Four bevelled faces give even a vertical spear a distinct silhouette from directly above.
    void facet(Vec3 a, Vec3 b, double base, double tip, int color, double alpha) {
        Vec3 axis = b.subtract(a).normalize();
        Vec3 side = axis.cross(abs(axis.y) > .99 ? X : UP).normalize();
        Vec3 next = axis.cross(side);
        for (int i = 0; i < 4; i++) {
            face(a.add(side.scale(base)), a.add(next.scale(base)), b.add(next.scale(tip)), b.add(side.scale(tip)),
                    color, alpha * (i % 2 == 0 ? .64 : 1));
            Vec3 previous = side;
            side = next;
            next = previous.reverse();
        }
    }
}
