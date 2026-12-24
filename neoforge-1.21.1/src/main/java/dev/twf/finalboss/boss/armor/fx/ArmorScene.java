package dev.twf.finalboss.boss.armor.fx;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** All subtraction of the camera position happens in double precision. Player
 * attachments share one moving body frame; traces and released shots do not. */
final class ArmorScene {
    static final int WHITE = 0xfff9ee, GOLD = 0xffce63, ICE = 0x75f5ff, BLUE = 0x357aff,
            PINK = 0xff83d9, LILAC = 0xd3acff, VIOLET = 0x7941ec, SILVER = 0xd8e8ff;
    static final int[] STARS = { PINK, ICE, GOLD };
    static final Vec3 UP = new Vec3(0, 1, 0);
    static final double TURN = 2 * PI;

    final ArmorCanvas g;
    final Vec3 eye, look, feet, forward, right, up, front, heart, waist;
    final double now;
    final boolean first, low;

    ArmorScene(ArmorCanvas g, Vec3 eye, Vec3 look, double now, boolean first, boolean low,
               Vec3 position, double yaw, double lean, double height, boolean crouch) {
        this.g = g;
        this.eye = eye;
        this.look = look;
        this.now = now;
        this.first = first;
        this.low = low;
        feet = position.subtract(eye);
        forward = new Vec3(-sin(yaw), 0, cos(yaw));
        right = forward.cross(UP);
        up = UP.scale(cos(lean)).add(forward.scale(sin(lean)));
        front = forward.scale(cos(lean)).subtract(UP.scale(sin(lean)));
        waist = feet.add(0, height * .5, 0);
        // PlayerRenderer scales both the -1.501 translation and the posed armor.
        // Crouching also offsets the player by 2 px and the body pivot by 3.2 px.
        double scale = .9375;
        double pivot = (1.501 - (crouch ? .2 : 0)) * scale - (crouch ? .125 : 0);
        Vec3 neck = height < 1 ? waist.add(up.scale(.54)) : feet.add(0, pivot, 0);
        heart = neck.add(up.scale(-5.5 / 16 * scale)).add(front.scale(.26 * scale));
    }

    void draw(ArmorState state) {
        if (!first && state.bell.live(now)) PieceArt.bell(this, state.bell, state.toll);
        if (state.echo.live(now)) PieceArt.echo(this, state.echo);
        if (state.roots.live(now)) PieceArt.roots(this, state.roots);
        if (state.stars > 0 && !first) GuardArt.orbit(this, state);
        if (state.open.live(now)) GuardArt.open(this, state.open);
        if (state.ward.live(now) || state.fracture.live(now)) GuardArt.shield(this, state);
        if (state.flight != null) SalvoArt.draw(this, state.flight);
    }

    static double unit(double x) { return min(1, max(0, x)); }
    static double smooth(double x) { x = unit(x); return x * x * (3 - 2 * x); }
    static int paint(int rgb, double alpha) { return rgb | (int)(255 * unit(alpha)) << 24; }
    static Vec3 radial(double angle) { return new Vec3(cos(angle), 0, sin(angle)); }
    static Vec3 horizontal(Vec3 d, Vec3 fallback) {
        return d.horizontalDistanceSqr() < 1e-8 ? fallback : new Vec3(d.x, 0, d.z).normalize();
    }
    double near(Vec3 p) { return unit((p.length() - .34) * 2); }

    /** DyingStar-style bright central strand with a tapered, colored outer envelope.
     * Clip before expanding the ribbon, including shots that pass through the camera. */
    void trail(Vec3 head, Vec3 tail, double width, int color, int edge, double power) {
        double a = head.dot(look), b = tail.dot(look);
        if (max(a, b) < .2 || power < .005) return;
        if (a < .2) {
            head = head.lerp(tail, (.2 - a) / (b - a));
            power *= .12;
        } else if (b < .2) tail = tail.lerp(head, (.2 - b) / (a - b));
        Vec3 n = head.cross(tail);
        if (n.lengthSqr() < 1e-10) return;
        Vec3 side = n.normalize().scale(min(width, head.length() * .085));
        double k = power * near(head);
        g.stroke(head, tail, side, Vec3.ZERO, color, edge, .68 * k, 0);
        if (!low) g.stroke(head, tail, side.scale(.21), Vec3.ZERO, WHITE, color, k, 0);
    }

    /** Closed diamond with four differently lit bevels, not a camera-facing sprite. */
    void crystal(Vec3 base, Vec3 tip, Vec3 width, int face, int shade, double alpha) {
        if (alpha < .01 || width.lengthSqr() < 1e-9) return;
        Vec3 middle = base.lerp(tip, .43);
        Vec3 ridge = tip.subtract(base).cross(width).normalize().scale(width.length() * .68);
        Vec3 a = middle.add(width), b = middle.add(ridge), c = middle.subtract(width), d = middle.subtract(ridge);
        g.quad(a, tip, b, base, paint(shade, alpha));
        g.quad(b, tip, c, base, paint(face, alpha));
        g.quad(c, tip, d, base, paint(shade, alpha * .86));
        g.quad(d, tip, a, base, paint(face, alpha * .93));
        g.beam(tip, a, width.length() * .28, WHITE, alpha * .87);
    }
}
