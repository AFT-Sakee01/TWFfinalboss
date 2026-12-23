package dev.twf.finalboss.weapon.greatsword;

import dev.twf.finalboss.weapon.RelicRenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Camera-relative, depth-tested surfaces and additive light. Never writes depth or changes blocks. */
final class HoofLight implements AutoCloseable {
    private static final class Layer extends RenderType {
        private Layer() {
            super("hoof_light", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, () -> {}, () -> {});
        }
        static RenderType layer(String name, boolean luminous) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, !luminous, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(luminous ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                            .setOutputState(RelicRenderTarget.INSTANCE).setCullState(NO_CULL).createCompositeState(false));
        }
    }

    private static final RenderType BODY = Layer.layer("twf_hoof_metal", false);
    private static final RenderType LIGHT = Layer.layer("twf_hoof_light", true);
    private static final MultiBufferSource.BufferSource SURFACES = MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    private static final MultiBufferSource.BufferSource GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(131072));
    private final VertexConsumer glow = GLOW.getBuffer(LIGHT);
    final VertexConsumer body = SURFACES.getBuffer(BODY);
    final Vec3 eye, left, up, look;
    final boolean minimal, detailed;
    private final Matrix4f view;

    HoofLight(Camera camera, PoseStack pose) {
        view = new Matrix4f(pose.last().pose());
        eye = camera.getPosition();
        left = new Vec3(camera.getLeftVector());
        up = new Vec3(camera.getUpVector());
        look = new Vec3(camera.getLookVector());
        var quality = Minecraft.getInstance().options.particles().get();
        minimal = quality == ParticleStatus.MINIMAL;
        detailed = quality == ParticleStatus.ALL;
    }

    @Override
    public void close() {
        SURFACES.endBatch(BODY);
        GLOW.endBatch(LIGHT);
    }

    static double clamp(double n) {
        return Math.min(1, Math.max(0, n));
    }

    double fade(Vec3 p) {
        if (p.dot(look) < -1.8) return 0;
        double d = p.length();
        return clamp((48 - d) / 10) * clamp((d - 0.34) / 1.4);
    }

    private void vertex(VertexConsumer out, Vec3 p, int c, double alpha) {
        out.addVertex(view, (float) p.x, (float) p.y, (float) p.z)
                .setColor(c >> 16 & 255, c >> 8 & 255, c & 255, (int) (255 * clamp(alpha)));
    }

    void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double power) {
        vertex(body, a, color, power);
        vertex(body, b, color, power);
        vertex(body, c, color, power);
        vertex(body, d, color, power);
    }

    void stroke(Vec3 a, Vec3 b, Vec3 widthA, Vec3 widthB, int hueA, int hueB, double powerA, double powerB) {
        if (Math.max(powerA, powerB) < .004 || (a.dot(look) < 0 && b.dot(look) < 0)) return;
        for (int sign = -1; sign <= 1; sign += 2) {
            vertex(glow, a, hueA, powerA);
            vertex(glow, b, hueB, powerB);
            vertex(glow, b.add(widthB.scale(sign)), hueB, 0);
            vertex(glow, a.add(widthA.scale(sign)), hueA, 0);
        }
    }

    void beam(Vec3 a, Vec3 b, double width, int color, double power) {
        if (power < .004 || a.distanceToSqr(b) < 1e-9) return;
        Vec3 sideways = b.subtract(a).cross(a).normalize();
        if (sideways.lengthSqr() < .1) sideways = left;
        Vec3 edge = sideways.scale(Math.min(width, Math.min(a.length(), b.length()) * .105));
        stroke(a, b, edge, edge, color, color, power, power);
    }

    void star(Vec3 p, double radius, int hue, double intensity) {
        if (p.dot(look) < .22 || intensity < .01) return;
        radius = Math.min(p.length() * .14, radius);
        Vec3 x = left.scale(radius), y = up.scale(radius);
        if (!minimal) {
            for (int i = 0; i < 4; i++) {
                Vec3 a = i < 2 ? x : x.reverse();
                Vec3 b = i == 1 || i == 2 ? y : y.reverse();
                vertex(glow, p, hue, .75 * intensity);
                vertex(glow, p.add(a), hue, 0);
                vertex(glow, p.add(a.add(b).scale(.71)), hue, 0);
                vertex(glow, p.add(b), hue, 0);
            }
        }
        beam(p.subtract(x), p.add(x), radius * .07, hue, intensity);
        beam(p.subtract(y.scale(.72)), p.add(y.scale(.72)), radius * .055, 0xfff6d3, intensity);
    }
}
