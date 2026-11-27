package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.DefaultPreset;
import io.github.alexlacy.dominion.planner.PlannerConfig;
import io.github.alexlacy.dominion.planner.PresetText;
import io.github.alexlacy.dominion.planner.RegionSpec;
import io.github.alexlacy.dominion.planner.VeinSpec;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * config/dominion-worldgen.toml: settings for NEW Dominion worlds. A world keeps the settings it was
 * created with (they are saved in the world), so editing this never changes an existing map.
 */
public final class WorldgenConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue PLAYERS = BUILDER
            .comment("How many players the world is for. Land and ore veins grow with the group so each player gets about the same share.",
                    "4 players makes a continent about 1,300 blocks across.")
            .defineInRange("players", 4, 1, 200);

    public static final ModConfigSpec.DoubleValue WORLD_SIZE = BUILDER
            .comment("Multiplies the world's width for the same group. 1 is standard, 0.75 is cosier, 1.5 is roomier.")
            .defineInRange("worldSize", 1.0, 0.25, 4.0);

    public static final ModConfigSpec.DoubleValue LAND_FRACTION = BUILDER
            .comment("Share of the world-border square that is land; the rest is the ocean ring around the continent.")
            .defineInRange("landFraction", 0.55, 0.1, 0.9);

    public static final ModConfigSpec.DoubleValue ORE_AMOUNT = BUILDER
            .comment("Multiplies the number of ore veins. 1 is standard.")
            .defineInRange("oreAmount", 1.0, 0.1, 10.0);

    public static final ModConfigSpec.DoubleValue VEIN_SIZE = BUILDER
            .comment("Multiplies each vein's size. 1 is standard. Veins never grow past about a third of their region.")
            .defineInRange("veinSize", 1.0, 0.25, 4.0);

    public static final ModConfigSpec.IntValue REGION_SIZE = BUILDER
            .comment("Advanced: fixed side of each biome region in blocks, ignoring players and worldSize. 0 = work it out from players.",
                    "Only used when nothing else sets the size (a dedicated server's world). The Customize screen always wins.",
                    "(Replaces the old 'regionSize' setting, which is ignored.)")
            .defineInRange("fixedRegionSize", 0, 0, 4096);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> REGIONS = BUILDER
            .comment("Biome regions, one per line: '<biome> <band> [island]'. Bands, cold to hot: " + PresetText.bands() + ".",
                    "Each land biome gets one region; islands sit offshore. Remove a line to leave that biome out.")
            .defineList("regions", PresetText.formatRegions(DefaultPreset.REGIONS), () -> "minecraft:plains TEMPERATE",
                    o -> o instanceof String s && validRegion(s));

    public static final ModConfigSpec.ConfigValue<List<? extends String>> VEINS = BUILDER
            .comment("Ore veins for a 4-player world, one per line: '<ore> <veins per home region> <radius in blocks> <home biomes, comma separated>'.",
                    "Vein counts scale with players and oreAmount; radius scales with veinSize.",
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

    /** What a new world starts from: the config file's values, or the defaults if it isn't loaded. */
    public record Inputs(int players, double worldSize, double landFraction, double oreAmount, double veinSize, int regionSize,
                         List<RegionSpec> regions, List<VeinSpec> baseVeins) {
        public static Inputs defaults() {
            return new Inputs(PlannerConfig.BASE_PLAYERS, 1.0, 0.55, 1.0, 1.0, 0, DefaultPreset.REGIONS, DefaultPreset.VEINS);
        }

        public PlannerConfig toPlanner() {
            PlannerConfig c = PlannerConfig.forPlayers(players, worldSize, landFraction, oreAmount, veinSize, regions, baseVeins);
            return regionSize > 0 ? c.withRegionSize(regionSize) : c;
        }
    }

    public static Inputs inputs() {
        try {
            return new Inputs(PLAYERS.get(), WORLD_SIZE.get(), LAND_FRACTION.get(), ORE_AMOUNT.get(), VEIN_SIZE.get(), REGION_SIZE.get(),
                    PresetText.parseRegions(List.copyOf(REGIONS.get())), PresetText.parseVeins(List.copyOf(VEINS.get())));
        } catch (RuntimeException e) {
            Dominion.LOGGER.warn("dominion-worldgen.toml not usable yet ({}); using default world settings", e.toString());
            return Inputs.defaults();
        }
    }
}
