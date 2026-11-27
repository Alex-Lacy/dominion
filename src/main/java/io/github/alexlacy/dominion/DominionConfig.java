package io.github.alexlacy.dominion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config. World-creation settings (region size, players, cell size) move to the world preset in milestone 1. */
public final class DominionConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue ENFORCE_PROTECTION = BUILDER
            .comment("Enforce claim protection. Off by default while the claims prototype is being built.")
            .define("enforceProtection", false);

    public static final ModConfigSpec.IntValue CELL_CHUNKS = BUILDER
            .comment("Claim cell side in chunks. The planner will derive this per world; 14 is the default world.")
            .defineInRange("cellChunks", 14, 2, 24);

    public static final ModConfigSpec.IntValue FOUNDING_GAP_CELLS = BUILDER
            .comment("Minimum gap in cells between a new Founding Stone and any existing claim.")
            .defineInRange("foundingGapCells", 4, 0, 64);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private DominionConfig() {}
}
