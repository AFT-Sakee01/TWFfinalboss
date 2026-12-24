package dev.twf.finalboss.boss.armor.fx;

import net.minecraft.world.phys.Vec3;

/** Camera-relative vertices, full-bright facets before additive light. */
public interface ArmorCanvas {
    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb);
    void beam(Vec3 a, Vec3 b, double width, int rgb, double power);
    void stroke(Vec3 a, Vec3 b, Vec3 edgeA, Vec3 edgeB, int from, int to, double hot, double cold);
    void star(Vec3 p, double radius, int rgb, double power);
    void disc(Vec3 p, double radius, int rgb, double power);
    void pool(Vec3 p, double radius, int rgb, double power);
    void ring(Vec3 p, double radius, double width, int rgb, double power);
}
