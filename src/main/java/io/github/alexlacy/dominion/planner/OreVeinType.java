package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * An ore vein type as configured, before a world is sized: home biomes, veins in all for a 4-player world
 * (they scale with players), and ore blocks per player for a season (see {@link OreEconomy}).
 * <p>
 * pool and deny shape where the ore may go when the world's ore homes are random ({@link OreHomes}): BANDS
 * (the default) is every land biome in the climate bands its homes cover, LIST is only its homes; a denied
 * biome never gets this ore.
 */
public record OreVeinType(String name, List<String> homes, int veinsFor4, int blocksPerPlayer, Pool pool, List<String> deny) {
    public enum Pool { BANDS, LIST }

    public OreVeinType {
        homes = List.copyOf(homes);
        deny = List.copyOf(deny);
    }

    public OreVeinType(String name, List<String> homes, int veinsFor4, int blocksPerPlayer) {
        this(name, homes, veinsFor4, blocksPerPlayer, Pool.BANDS, List.of());
    }

    public OreVeinType withHomes(List<String> newHomes) {
        return new OreVeinType(name, newHomes, veinsFor4, blocksPerPlayer, pool, deny);
    }
}
