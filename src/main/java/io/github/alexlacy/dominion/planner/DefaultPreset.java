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

    /** Ore vein types; ore per player comes from {@link OreEconomy}. Veins per home are for 4 players. */
    public static final List<OreVeinType> VEINS = List.of(
            vein("coal", 3, "minecraft:swamp", "minecraft:old_growth_pine_taiga", "minecraft:plains"),
            vein("iron", 2, "minecraft:badlands", "minecraft:windswept_hills", "minecraft:savanna_plateau"),
            vein("copper", 2, "minecraft:stony_peaks", "minecraft:mangrove_swamp", "minecraft:windswept_savanna"),
            vein("gold", 2, "minecraft:wooded_badlands", "minecraft:jagged_peaks"),
            vein("redstone", 2, "minecraft:desert", "minecraft:dark_forest"),
            vein("lapis", 2, "minecraft:snowy_slopes", "minecraft:jungle"),
            vein("diamond", 1, "minecraft:frozen_peaks", "minecraft:bamboo_jungle", "minecraft:old_growth_spruce_taiga"));

    private static OreVeinType vein(String name, int perHome, String... homes) {
        return new OreVeinType(name, List.of(homes), perHome, OreEconomy.blocksPerPlayer(name));
    }

    private DefaultPreset() {}
}
