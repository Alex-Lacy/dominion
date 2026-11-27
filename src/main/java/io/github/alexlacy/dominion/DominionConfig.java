package io.github.alexlacy.dominion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config. World-creation settings (region size, players, cell size) move to the world preset in milestone 1. */
public final class DominionConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue ENFORCE_PROTECTION = BUILDER
            .comment("Enforce claim protection: outsiders can't break or place blocks in a claim, explosions and mobs spare claims.")
            .define("enforceProtection", true);

    public static final ModConfigSpec.BooleanValue WILDERNESS_RULES = BUILDER
            .comment("In Dominion worlds, unclaimed land is wilderness: natural blocks can't be broken, placed blocks vanish after 10 to 30 minutes, and containers can't be placed.")
            .define("wildernessRules", true);

    public static final ModConfigSpec.IntValue CELL_CHUNKS = BUILDER
            .comment("Claim cell side in chunks outside Dominion worlds. Dominion worlds pick their own when first opened (about 100 cells per player).")
            .defineInRange("cellChunks", 14, 2, 24);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private DominionConfig() {}
}
