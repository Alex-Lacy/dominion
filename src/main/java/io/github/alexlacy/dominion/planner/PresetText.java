package io.github.alexlacy.dominion.planner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The one-line text forms used in the config file and in saved worlds.
 * Region: "minecraft:plains TEMPERATE" or "minecraft:mushroom_fields WET island".
 * Vein:   "coal 3 96 minecraft:swamp,minecraft:plains" (name, veins per home region, radius in blocks, home biomes).
 */
public final class PresetText {
    private PresetText() {}

    public static RegionSpec parseRegion(String line) {
        String[] p = line.trim().split("\\s+");
        if (p.length < 2 || p.length > 3) {
            throw new IllegalArgumentException("region should be '<biome> <band> [island]': " + line);
        }
        Band band = Band.valueOf(p[1].toUpperCase(Locale.ROOT));
        RegionSpec.Kind kind = RegionSpec.Kind.LAND;
        if (p.length == 3) {
            if (!p[2].equalsIgnoreCase("island")) throw new IllegalArgumentException("third word must be 'island': " + line);
            kind = RegionSpec.Kind.ISLAND;
        }
        return new RegionSpec(biomeId(p[0]), band, kind);
    }

    public static String format(RegionSpec r) {
        return r.biome() + " " + r.band() + (r.kind() == RegionSpec.Kind.ISLAND ? " island" : "");
    }

    public static VeinSpec parseVein(String line) {
        String[] p = line.trim().split("\\s+");
        if (p.length != 4) {
            throw new IllegalArgumentException("vein should be '<name> <per home> <radius> <biome,biome,...>': " + line);
        }
        int perHome = Integer.parseInt(p[1]);
        int radius = Integer.parseInt(p[2]);
        if (perHome < 0 || radius < 4) throw new IllegalArgumentException("vein needs per home >= 0 and radius >= 4: " + line);
        List<String> homes = new ArrayList<>();
        for (String h : p[3].split(",")) if (!h.isBlank()) homes.add(biomeId(h.trim()));
        return new VeinSpec(p[0].toLowerCase(Locale.ROOT), homes, perHome, radius);
    }

    public static String format(VeinSpec v) {
        return v.name() + " " + v.perHome() + " " + v.radius() + " " + String.join(",", v.homes());
    }

    public static List<RegionSpec> parseRegions(List<String> lines) {
        return lines.stream().filter(l -> !l.isBlank()).map(PresetText::parseRegion).toList();
    }

    public static List<VeinSpec> parseVeins(List<String> lines) {
        return lines.stream().filter(l -> !l.isBlank()).map(PresetText::parseVein).toList();
    }

    public static List<String> formatRegions(List<RegionSpec> regions) {
        return regions.stream().map(PresetText::format).toList();
    }

    public static List<String> formatVeins(List<VeinSpec> veins) {
        return veins.stream().map(PresetText::format).toList();
    }

    static String biomeId(String s) {
        return s.contains(":") ? s : "minecraft:" + s;
    }

    public static String bands() {
        return Arrays.toString(Band.values());
    }
}
