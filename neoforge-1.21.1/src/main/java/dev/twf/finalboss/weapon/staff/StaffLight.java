package dev.twf.finalboss.weapon.staff;

import dev.twf.finalboss.weapon.RelicRenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Camera-relative geometry. Paint the translucent crystal facets before the additive light. */
final class StaffLight {
    private static final class Pass extends RenderType {
        private Pass() {
            super("twf_staff", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, () -> {}, () -> {});
        }

        static RenderType createPass(String name, boolean additive) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                            .setTransparencyState(additive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_WRITE).setOutputState(RelicRenderTarget.INSTANCE)
                            .createCompositeState(false));
        }
    }

    private static final RenderType CRYSTAL = Pass.createPass("twf_eclipse_crystal", false);
    private static final RenderType LIGHT = Pass.createPass("twf_eclipse_light", true);
    private static final MultiBufferSource.BufferSource SOLID = MultiBufferSource.immediate(new ByteBufferBuilder(65536));
    private static final MultiBufferSource.BufferSource GLOW = MultiBufferSource.immediate(new ByteBufferBuilder(131072));
    private final VertexConsumer solid = SOLID.getBuffer(CRYSTAL);
    private final VertexConsumer glow = GLOW.getBuffer(LIGHT);
    private final Matrix4f pose;
    final Vec3 eye, left, up, look;
    final boolean minimal;

    StaffLight(Camera camera, Matrix4f pose, boolean minimal) {
        eye = camera.getPosition();
        left = new Vec3(camera.getLeftVector());
        up = new Vec3(camera.getUpVector());
        look = new Vec3(camera.getLookVector());
        this.pose = pose;
        this.minimal = minimal;
    }

    void finish() {
        SOLID.endBatch(CRYSTAL);
        GLOW.endBatch(LIGHT);
    }

    static double sat(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private void vertex(VertexConsumer out, Vec3 p, int color, double light) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (255 * sat(light)));
    }

    void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double opacity) {
        vertex(solid, a, color, opacity);
        vertex(solid, b, color, opacity);
        vertex(solid, c, color, opacity);
        vertex(solid, d, color, opacity);
    }

    Vec3 polar(Vec3 p, double angle, double radius) {
        return p.add(left.scale(radius * Math.cos(angle))).add(up.scale(radius * Math.sin(angle)));
    }

    void halo(Vec3 p, double radius, int color, double power) {
        if (power < .005 || p.dot(look) < .2) return;
        double r = Math.min(radius, p.length() * .19);
        Vec3 a = p.add(left.scale(r));
        for (int i = 1; i <= 4; i++) {
            Vec3 b = polar(p, i * Math.PI / 2, r);
            vertex(glow, p, color, power);
            vertex(glow, a, color, 0);
            vertex(glow, polar(p, (i - .5) * Math.PI / 2, r), color, 0);
            vertex(glow, b, color, 0);
            a = b;
        }
    }

    void line(Vec3 a, Vec3 b, double width, int color, double light) {
        taper(a, b, width, width, color, light, light);
    }

    // Soft edges, independently tapered ends and a near-plane width limit for first person.
    void taper(Vec3 a, Vec3 b, double w0, double w1, int color, double l0, double l1) {
        if (Math.max(l0, l1) < .005) return;
        double z0 = a.dot(look), z1 = b.dot(look);
        if (Math.max(z0, z1) <= .18) return;
        if (z0 < .18) a = a.lerp(b, (.18 - z0) / (z1 - z0));
        if (z1 < .18) b = b.lerp(a, (.18 - z1) / (z0 - z1));
        Vec3 normal = a.cross(b).normalize();
        if (normal.lengthSqr() < .01) normal = left;
        Vec3 edge0 = normal.scale(Math.min(w0, a.length() * .075));
        Vec3 edge1 = normal.scale(Math.min(w1, b.length() * .075));
        vertex(glow, a, color, l0);
        vertex(glow, b, color, l1);
        vertex(glow, b.add(edge1), color, 0);
        vertex(glow, a.add(edge0), color, 0);
        vertex(glow, a, color, l0);
        vertex(glow, b, color, l1);
        vertex(glow, b.subtract(edge1), color, 0);
        vertex(glow, a.subtract(edge0), color, 0);
    }

    void star(Vec3 p, double size, int color, double light) {
        if (p.dot(look) < .2 || light < .01) return;
        double r = Math.min(size, p.length() * .09);
        halo(p, r * 1.6, color, light * .54);
        halo(p, r * .42, 0xfffaff, light);
        Vec3 x = left.scale(r), y = up.scale(r * .83);
        line(p.subtract(x), p.add(x), r * .082, color, light);
        line(p.subtract(y), p.add(y), r * .065, 0xfffaff, light);
    }
}
