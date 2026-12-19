package dominion.worldgen;

import dominion.Dominion;
import dominion.planner.DefaultPreset;
import dominion.planner.OreHomes;
import dominion.planner.PlannerConfig;
import dominion.planner.PresetText;
import dominion.planner.RegionSpec;
import dominion.planner.OreVeinType;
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
            .comment("Multiplies the ore in every vein. 1 is standard (2.5x what players need in a season).")
            .defineInRange("oreAmount", 1.0, 0.1, 10.0);

    public static final ModConfigSpec.DoubleValue VEIN_SIZE = BUILDER
            .comment("Multiplies each vein's size; the same ore is spread thinner or packed tighter. 1 is standard.",
                    "Veins never grow past about a third of their region, or shrink until they'd be solid ore.")
            .defineInRange("veinSize", 1.0, 0.25, 4.0);

    public static final ModConfigSpec.DoubleValue VEIN_COUNT = BUILDER
            .comment("Multiplies the number of ore veins; the same ore is shared over them. Below 1: fewer, bigger veins",
                    "(more to fight and trade over); above 1: more, smaller ones. 1 is standard: for 4 players, 2 diamond veins.")
            .defineInRange("veinCount", 1.0, 0.25, 4.0);

    public static final ModConfigSpec.DoubleValue VEIN_SHAPE = BUILDER
            .comment("Vein shape: 1 = upright ore bodies, taller than they are long (dig a quarry down into them); 0 = flat,",
                    "wide seams (follow them with tunnels). Veins always stay at least 12 blocks under the ground and seabed.")
            .defineInRange("veinShape", 1.0, 0.0, 1.0);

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

    public static final ModConfigSpec.ConfigValue<String> ORE_HOMES = BUILDER
            .comment("Where ore veins go. random (default): each ore picks from every land biome in the climate bands its listed homes",
                    "cover, spaced as far apart as they fit, so the ore biomes differ every world. listed: the same spacing, but only the",
                    "listed homes. fixed: the older ordered placement (vein 1 to the first listed biome, vein 2 to the second...).",
                    "A world keeps the mode it was made with; worlds made before this setting are fixed.")
            .define("oreHomes", "random", o -> o instanceof String s && validOreHomes(s));

    public static final ModConfigSpec.ConfigValue<List<? extends String>> VEINS = BUILDER
            .comment("Ore veins, one per line: '<ore> <veins in all for 4 players> <ore blocks per player> <home biomes, comma separated> [pool=list] [deny=biome,...]'.",
                    "With oreHomes random, an ore may go to any land biome in the climate bands of its homes (pool=list: only its homes), never to a denied biome.",
                    "With oreHomes fixed, home biomes are in order: vein 1 goes to the first, vein 2 to the second, looping round; every vein sits 3 claim cells from every other,",
                    "and one whose biome has no room moves on to the next biome on its list. Vein counts grow with players (in step up to 4, then the square root) and veinCount.",
                    "Total ore = players x ore blocks per player x oreAmount, split evenly over the veins.",
                    "(Replaces the old 'oreVeins' list, which counted veins per home and is ignored.)",
                    "Default ore per player is 2.5x what a player needs in a 16-week season (see OreEconomy in the source).",
                    "Ores: coal, iron, copper, gold, redstone, lapis, diamond, tin. Ore appears nowhere else.",
                    "Tin is added to new worlds by itself when a tin mod is installed (unless switched off when making the world).")
            .defineList("veins", PresetText.formatVeinTypes(DefaultPreset.VEINS), () -> "coal 1 1000 minecraft:plains",
                    o -> o instanceof String s && validVein(s));

    public static final ModConfigSpec.ConfigValue<List<? extends String>> ORES_OFF = BUILDER
            .comment("Ores a new world gets no veins of, and asks no tribute in: any of coal, iron, copper, gold, redstone, lapis, diamond, tin.",
                    "For dedicated servers (the Create World screen's Ores... button does the same for one world). Read only when a world is created.",
                    "With coal or iron off there is no natural source: players will depend on villagers and loot. With tin off no tin generates.")
            .defineListAllowEmpty("oresOff", List.of(), () -> "tin", o -> o instanceof String s && dominion.planner.OreChoice.ORES.contains(s));

    /** The config's ores to leave out of a new world; empty if the file isn't usable yet. */
    public static List<String> oresOff() {
        try {
            return List.copyOf(ORES_OFF.get());
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public static final ModConfigSpec.BooleanValue DOMINION_ON_NEW_SERVERS = BUILDER
            .comment("Dedicated servers: make a new world a Dominion world (sets level-type in server.properties before the world",
                    "exists). The first start also stops once so you can edit this file. false = leave server.properties alone.")
            .define("dominionOnNewServers", true);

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

    private static boolean validOreHomes(String s) {
        try {
            dominion.planner.OreHomes.parse(s);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean validVein(String s) {
        try {
            return OreVeinPiece.knownOre(PresetText.parseVeinType(s).name());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** What a new world starts from: the config file's values, or the defaults if it isn't loaded. */
    public record Inputs(int players, double worldSize, double landFraction, double oreAmount, double veinSize, double veinCount,
                         double veinShape, int regionSize, List<RegionSpec> regions, List<OreVeinType> baseVeins, OreHomes oreHomes) {
        public static Inputs defaults() {
            return new Inputs(PlannerConfig.BASE_PLAYERS, 1.0, 0.55, 1.0, 1.0, 1.0, 1.0, 0, DefaultPreset.REGIONS, DefaultPreset.VEINS, OreHomes.RANDOM);
        }

        public PlannerConfig toPlanner() {
            PlannerConfig c = PlannerConfig.forPlayers(players, worldSize, landFraction, oreAmount, veinSize, veinCount, veinShape, oreHomes, regions, baseVeins);
            return regionSize > 0 ? c.withRegionSize(regionSize) : c;
        }
    }

    /** Home lists earlier versions wrote as the default (unordered); a file still holding one gets today's list. */
    private static final java.util.Map<String, List<List<String>>> OLD_DEFAULT_HOMES = java.util.Map.of(
            "coal", List.of(List.of("swamp", "old_growth_pine_taiga", "plains")),
            "iron", List.of(List.of("badlands", "windswept_hills", "savanna_plateau"), List.of("badlands", "windswept_hills", "old_growth_birch_forest"),
                    List.of("badlands", "windswept_hills", "old_growth_birch_forest", "windswept_gravelly_hills", "eroded_badlands", "birch_forest")),
            "copper", List.of(List.of("stony_peaks", "mangrove_swamp", "windswept_savanna")),
            "gold", List.of(List.of("wooded_badlands", "jagged_peaks")),
            "redstone", List.of(List.of("desert", "dark_forest"), List.of("desert", "dark_forest", "savanna_plateau", "pale_garden")),
            "lapis", List.of(List.of("snowy_slopes", "jungle")),
            "diamond", List.of(List.of("frozen_peaks", "bamboo_jungle", "old_growth_spruce_taiga"), List.of("snowy_plains", "bamboo_jungle", "old_growth_spruce_taiga")));

    /** Ore per player that earlier versions wrote as the default, where it has changed since (redstone was 600 a season at 4.5 a block). */
    private static final java.util.Map<String, Integer> OLD_DEFAULT_BLOCKS = java.util.Map.of("redstone", 334);

    /** A config file from before ordered vein lists still has the old default homes: swap in the new ordered ones. */
    static List<dominion.planner.OreVeinType> upgradeHomes(List<dominion.planner.OreVeinType> veins) {
        List<dominion.planner.OreVeinType> out = new java.util.ArrayList<>();
        for (var v : veins) {
            var old = OLD_DEFAULT_HOMES.getOrDefault(v.name(), List.of());
            List<String> bare = v.homes().stream().map(h -> h.startsWith("minecraft:") ? h.substring(10) : h).toList();
            var now = DefaultPreset.VEINS.stream().filter(d -> d.name().equals(v.name())).findFirst();
            if (now.isPresent() && old.contains(bare)) {
                // The old default homes: today's homes and pool, and today's ore per player if it was the old default too.
                var d = now.get();
                int blocks = v.blocksPerPlayer() == OLD_DEFAULT_BLOCKS.getOrDefault(v.name(), -1) ? d.blocksPerPlayer() : v.blocksPerPlayer();
                out.add(new dominion.planner.OreVeinType(v.name(), d.homes(), v.veinsFor4(), blocks, d.pool(), v.deny()));
            } else {
                out.add(v);
            }
        }
        return out;
    }

    public static Inputs inputs() {
        try {
            return new Inputs(PLAYERS.get(), WORLD_SIZE.get(), LAND_FRACTION.get(), ORE_AMOUNT.get(), VEIN_SIZE.get(), VEIN_COUNT.get(),
                    VEIN_SHAPE.get(), REGION_SIZE.get(),
                    PresetText.parseRegions(List.copyOf(REGIONS.get())), upgradeHomes(PresetText.parseVeinTypes(List.copyOf(VEINS.get()))),
                    OreHomes.parse(ORE_HOMES.get()));
        } catch (RuntimeException e) {
            Dominion.LOGGER.warn("dominion-worldgen.toml not usable yet ({}); using default world settings", e.toString());
            return Inputs.defaults();
        }
    }
}
