package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * An ore vein type as placed in one world: home biomes, how many veins in all, and each vein's shape: radius
 * along its length, half height, width as a share of the radius, and the ore blocks it holds (before caves).
 * <p>
 * spacing is the least distance, in blocks along x or z, between this vein's centre and any other vein's, so
 * that no 3 x 3 block of claim cells holds two (three cells' width). With spacing, homes is an ordered list:
 * vein 1 goes to the first biome, vein 2 to the second, looping round, and a vein whose biome has no spot far
 * enough from the others moves on to the next biome in the list. spacing 0 is the older placement worlds were
 * made with: the count shared evenly over the homes, the seed picking which get the extra veins.
 */
public record VeinSpec(String name, List<String> homes, int count, int radius, int halfHeight, double width, int oreBlocks, int spacing) {
    public VeinSpec {
        homes = List.copyOf(homes);
        if (spacing < 0) throw new IllegalArgumentException("vein spacing can't be negative");
    }

    public VeinSpec withSpacing(int blocks) {
        return new VeinSpec(name, homes, count, radius, halfHeight, width, oreBlocks, blocks);
    }
}
