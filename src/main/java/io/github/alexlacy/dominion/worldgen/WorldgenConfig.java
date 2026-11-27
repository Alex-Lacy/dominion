package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.DefaultPreset;
import io.github.alexlacy.dominion.planner.PlannerConfig;
import io.github.alexlacy.dominion.planner.PresetText;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * config/dominion-worldgen.toml: settings for NEW Dominion worlds. A world keeps the settings it was
 * created with (they are saved in the world), so editing this never changes an existing map.
 */
public final class WorldgenConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue REGION_SIZE = BUILDER
            .comment("Side of the square area each biome gets, in blocks. 768 makes a continent about 5,300 blocks across.",
                    "The 'Dominion Test' world type uses a quarter of this.")
            .defineInRange("regionSize", 768, 64, 4096);

    public static final ModConfigSpec.DoubleValue LAND_FRACTION = BUILDER
            .comment("Share of the world-border square that is land; the rest is the ocean ring around the continent.")
            .defineInRange("landFraction", 0.55, 0.1, 0.9);

    public static final ModConfigSpec.DoubleValue VEIN_SIZE_SCALE = BUILDER
            .comment("Multiplies every vein's radius. 0.5 halves vein size, 2 doubles it.")
            .defineInRange("veinSizeScale", 1.0, 0.1, 4.0);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> REGIONS = BUILDER
            .comment("Biome regions, one per line: '<biome> <band> [island]'. Bands, cold to hot: " + PresetText.bands() + ".",
                    "Each land biome gets one region; islands sit offshore. Remove a line to leave that biome out.")
            .defineList("regions", PresetText.formatRegions(DefaultPreset.REGIONS), () -> "minecraft:plains TEMPERATE",
                    o -> o instanceof String s && validRegion(s));

    public static final ModConfigSpec.ConfigValue<List<? extends String>> VEINS = BUILDER
            .comment("Ore veins, one per line: '<ore> <veins per home region> <radius in blocks> <home biomes, comma separated>'.",
                    "Ores: coal, iron, copper, gold, redstone, lapis, diamond. Ore appears nowhere else.")
            .defineList("veins", PresetText.formatVeins(DefaultPreset.VEINS), () -> "coal 1 32 minecraft:plains",
                    o -> o instanceof String s && validVein(s));

    public static final ModConfigSpec SPEC = BUILDER.build();

    private WorldgenConfig() {}

    private static boolean validRegion(String s) {
        try {
            PresetText.parseRegion(s);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean validVein(String s) {
        try {
            return OreVeinPiece.knownOre(PresetText.parseVein(s).name());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The settings a new Dominion world gets, or the defaults if the config isn't loaded or doesn't add up. */
    public static PlannerConfig current() {
        try {
            return new PlannerConfig(REGION_SIZE.get(), LAND_FRACTION.get(),
                    PresetText.parseRegions(List.copyOf(REGIONS.get())), PresetText.parseVeins(List.copyOf(VEINS.get())))
                    .withVeinSizeScale(VEIN_SIZE_SCALE.get());
        } catch (RuntimeException e) {
            Dominion.LOGGER.warn("dominion-worldgen.toml not usable ({}); using default world settings", e.toString());
            return PlannerConfig.defaults();
        }
    }

    /** Settings for a world preset name: "default" or "test" (a quarter of the size, half-size veins). */
    public static PlannerConfig forPreset(String preset) {
        PlannerConfig base = current();
        if ("test".equals(preset)) {
            return base.withRegionSize(Math.max(64, base.regionSizeBlocks() / 4)).withVeinSizeScale(0.5);
        }
        return base;
    }

}
