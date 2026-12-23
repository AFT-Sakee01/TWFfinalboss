package dev.twf.finalboss.boss;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class KnightConfig {
    private static final ModConfigSpec.Builder CFG = new ModConfigSpec.Builder();
    static final int DEFAULT_HEALTH = 1000;
    static final ModConfigSpec.IntValue HEALTH = CFG.defineInRange("health",DEFAULT_HEALTH,10,100000);
    static final ModConfigSpec.IntValue EXTRA = CFG.defineInRange("extraHealthPerPlayer",0,0,100000);
    static final ModConfigSpec.DoubleValue DAMAGE = CFG.comment("Additional multiplier for the knight's base damage against players, before armor.")
            .defineInRange("incomingPlayerDamageScale",1.0,0,20);
    static final ModConfigSpec.DoubleValue OUTER = CFG.comment("Damage multiplier for outer spears beyond the battle floors. 0 disables exterior hits.")
            .defineInRange("outerSpearDamageMultiplier",10.0,0,100);
    static final ModConfigSpec.BooleanValue EXECUTE = CFG.comment("Execute repeated illegal attacks and sustained hovering. False pulls the offender back instead. Illegal damage is always blocked.")
            .define("lethalJudgement",true);
    static final ModConfigSpec.IntValue RADIUS = CFG.defineInRange("platformRadius",10,9,15);
    static final ModConfigSpec.IntValue CASTLE_RADIUS = CFG.comment("Legacy setting. Natural castles always use their full stone roof. platformRadius only sizes temporary arenas.")
            .defineInRange("castleRadius",24,9,24);
    static final ModConfigSpec.IntValue RANGED = CFG.comment("-1 alternates sets, 0 original, 63 all six replacements. Bits in order L1 S1 L2 S2 L3 S3.")
            .defineInRange("rangedMask",-1,-1,63);
    static final ModConfigSpec.BooleanValue COOP = CFG.define("cooperativeAttacks",true);
    public static final ModConfigSpec SPEC = CFG.build();
}
