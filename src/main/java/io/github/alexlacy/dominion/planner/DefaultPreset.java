package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * The default preset, generated from the design audit's data/biomes.json and data/preset.json.
 * Every surface biome once on the continent, the mushroom island offshore.
 */
public final class DefaultPreset {
    public static final List<RegionSpec> REGIONS = List.of(
            new RegionSpec("minecraft:snowy_plains", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:ice_spikes", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:snowy_taiga", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:grove", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:snowy_slopes", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:frozen_peaks", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:jagged_peaks", Band.FROZEN, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:taiga", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:old_growth_pine_taiga", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:old_growth_spruce_taiga", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:windswept_hills", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:windswept_gravelly_hills", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:windswept_forest", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:dappled_forest", Band.BOREAL, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:plains", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:sunflower_plains", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:forest", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:flower_forest", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:birch_forest", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:old_growth_birch_forest", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:dark_forest", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:pale_garden", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:meadow", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:cherry_grove", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:stony_peaks", Band.TEMPERATE, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:jungle", Band.WET, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:sparse_jungle", Band.WET, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:bamboo_jungle", Band.WET, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:swamp", Band.WET, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:mangrove_swamp", Band.WET, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:desert", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:savanna", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:savanna_plateau", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:windswept_savanna", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:badlands", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:eroded_badlands", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:wooded_badlands", Band.ARID, RegionSpec.Kind.LAND),
            new RegionSpec("minecraft:mushroom_fields", Band.WET, RegionSpec.Kind.ISLAND));

    /**
     * Ore vein types; ore per player comes from {@link OreEconomy}. Vein counts are for 4 players in all, and
     * rare ores have fewer veins than players, so not everyone can own one: diamonds, gold, redstone and
     * lapis are worth fighting and trading over. Homes are in order: vein 1 goes to the first biome, vein 2 to
     * the second, looping round when there are more veins than biomes, and every vein keeps three claim cells
     * from every other (see {@link VeinSpec}). Each list stays within bands that already have that ore.
     */
    public static final List<OreVeinType> VEINS = List.of(
            vein("coal", 6, "minecraft:plains", "minecraft:old_growth_pine_taiga", "minecraft:swamp", "minecraft:sunflower_plains", "minecraft:taiga", "minecraft:mangrove_swamp"),
            vein("iron", 4, "minecraft:badlands", "minecraft:windswept_hills", "minecraft:old_growth_birch_forest", "minecraft:windswept_gravelly_hills", "minecraft:eroded_badlands", "minecraft:birch_forest", "minecraft:snowy_taiga"),
            vein("copper", 3, "minecraft:stony_peaks", "minecraft:mangrove_swamp", "minecraft:windswept_savanna", "minecraft:meadow", "minecraft:sparse_jungle", "minecraft:savanna"),
            vein("gold", 2, "minecraft:wooded_badlands", "minecraft:jagged_peaks", "minecraft:eroded_badlands", "minecraft:frozen_peaks"),
            // Emerald and redstone share one vein, kept to the six mountains outside the frozen band (pool=list).
            listVein("redstone", 2, "minecraft:windswept_hills", "minecraft:windswept_gravelly_hills", "minecraft:windswept_forest",
                    "minecraft:meadow", "minecraft:cherry_grove", "minecraft:stony_peaks"),
            vein("lapis", 2, "minecraft:snowy_slopes", "minecraft:jungle", "minecraft:grove", "minecraft:sparse_jungle"),
            vein("diamond", 2, "minecraft:snowy_plains", "minecraft:bamboo_jungle", "minecraft:old_growth_spruce_taiga", "minecraft:ice_spikes"));

    /**
     * Tin: an eighth vein type, only in worlds made with a tin mod installed (see {@link OreChoice}). Its homes are a
     * fixed list (Balance, Dec 18) following the real tin belts: tropical placer tin (jungle), high plateau tin
     * (savanna plateau, wooded badlands) and cool-climate lode tin (taiga). At 4 players it lands in the boreal band
     * in most worlds, wet and arid in over half, and never in temperate, already the richest band.
     */
    public static final OreVeinType TIN = listVein("tin", 2, "minecraft:jungle", "minecraft:bamboo_jungle", "minecraft:savanna_plateau",
            "minecraft:wooded_badlands", "minecraft:old_growth_pine_taiga", "minecraft:taiga");

    private static OreVeinType vein(String name, int veinsFor4, String... homes) {
        return new OreVeinType(name, List.of(homes), veinsFor4, OreEconomy.blocksPerPlayer(name));
    }

    private static OreVeinType listVein(String name, int veinsFor4, String... homes) {
        return new OreVeinType(name, List.of(homes), veinsFor4, OreEconomy.blocksPerPlayer(name), OreVeinType.Pool.LIST, List.of());
    }

    private DefaultPreset() {}
}
