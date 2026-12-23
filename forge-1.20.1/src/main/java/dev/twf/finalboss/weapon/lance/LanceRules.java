package dev.twf.finalboss.weapon.lance;

/** Server ticks and horizontal distances from the fixed point under the caster's feet. */
final class LanceRules {
    static final int COOLDOWN = 160;
    static final int IMPACT = 40;
    static final int PIN_START = IMPACT - 10;
    static final double OUTER = 2.5;
    static final double INNER = 1.0;
    static final double STEP = 1.0;

    private LanceRules() {}

    static boolean pinWindow(long age, float attackStrength) {
        return age >= PIN_START && age < IMPACT && attackStrength >= 1.0F;
    }

    static int damageAt(double dx, double dy, double dz) {
        double radiusSquared = dx * dx + dz * dz;
        if (Math.abs(dy) > STEP || radiusSquared > OUTER * OUTER) return 0;
        return radiusSquared <= INNER * INNER ? 32 : 16;
    }

    // A rider and its mount can share one health bar. Keep the stronger contact.
    record Hit<T>(T target, int damage) {
        Hit<T> stronger(Hit<T> other) {
            return damage >= other.damage ? this : other;
        }
    }
}
