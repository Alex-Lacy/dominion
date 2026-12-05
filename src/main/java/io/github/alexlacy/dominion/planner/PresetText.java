package io.github.alexlacy.dominion.planner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The one-line text forms used in the config file and in saved worlds.
 * Region: "minecraft:plains TEMPERATE FLAT" or "minecraft:mushroom_fields WET FLAT island" (terrain optional,
 * see {@link Terrain}; defaults to the biome's usual shape).
 * Vein type (config): "coal 3 3750 minecraft:swamp,minecraft:plains [pool=list] [deny=...]" (ore, veins for 4 players, ore blocks per player, homes).
 * Vein (saved world): "coal 3 33 1667 minecraft:swamp,minecraft:plains" (ore, veins per home, radius, ore blocks per vein, homes).
 */
public final class PresetText {
    private PresetText() {}

    public static RegionSpec parseRegion(String line) {
        String[] p = line.trim().split("\\s+");
        if (p.length < 2 || p.length > 4) {
            throw new IllegalArgumentException("region should be '<biome> <band> [terrain] [island]': " + line);
        }
        String biome = biomeId(p[0]);
        Band band = Band.valueOf(p[1].toUpperCase(Locale.ROOT));
        RegionSpec.Kind kind = RegionSpec.Kind.LAND;
        Terrain terrain = Terrain.forBiome(biome);
        for (int i = 2; i < p.length; i++) {
            if (p[i].equalsIgnoreCase("island")) {
                kind = RegionSpec.Kind.ISLAND;
            } else {
                try {
                    terrain = Terrain.parse(p[i]);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("'" + p[i] + "' is not 'island' or a terrain " + java.util.Arrays.toString(Terrain.values()) + ": " + line);
                }
            }
        }
        return new RegionSpec(biome, band, kind, terrain);
    }

    public static String format(RegionSpec r) {
        return r.biome() + " " + r.band() + " " + r.terrain() + (r.kind() == RegionSpec.Kind.ISLAND ? " island" : "");
    }

    /**
     * A world's sized vein: "<ore> <veins> <radius> <half height> <width> <ore blocks per vein> <spacing> <homes>",
     * homes in order. Worlds made before vein spacing store the same without spacing (placed the older way).
     * Worlds made before veins had a shape store "<ore> <veins per home> <radius> <ore blocks per vein> <homes>",
     * read as the flat seams they were made with.
     */
    public static VeinSpec parseVein(String line) {
        String[] p = line.trim().split("\\s+");
        if (p.length == 5) {
            int perHome = Integer.parseInt(p[1]), radius = Integer.parseInt(p[2]), blocks = Integer.parseInt(p[3]);
            if (perHome < 0 || radius < 4 || blocks < 1) throw new IllegalArgumentException("vein numbers out of range: " + line);
            List<String> homes = homes(p[4]);
            return new VeinSpec(p[0].toLowerCase(Locale.ROOT), homes, perHome * homes.size(), radius,
                    OreEconomy.legacyHalfHeight(radius, blocks), OreEconomy.FLAT_WIDTH, blocks, 0);
        }
        if (p.length != 7 && p.length != 8) {
            throw new IllegalArgumentException("vein should be '<ore> <veins> <radius> <half height> <width> <ore blocks per vein> <spacing> <biome,biome,...>': " + line);
        }
        int spacing = p.length == 8 ? Integer.parseInt(p[6]) : 0;
        int count = Integer.parseInt(p[1]), radius = Integer.parseInt(p[2]), hh = Integer.parseInt(p[3]), blocks = Integer.parseInt(p[5]);
        double width = Double.parseDouble(p[4]);
        if (count < 0 || radius < 4 || hh < 2 || width < 0.1 || width > 1 || blocks < 1 || spacing < 0) throw new IllegalArgumentException("vein numbers out of range: " + line);
        return new VeinSpec(p[0].toLowerCase(Locale.ROOT), homes(p[p.length - 1]), count, radius, hh, width, blocks, spacing);
    }

    public static String format(VeinSpec v) {
        return v.name() + " " + v.count() + " " + v.radius() + " " + v.halfHeight() + " " + String.format(Locale.ROOT, "%.3f", v.width())
                + " " + v.oreBlocks() + (v.spacing() > 0 ? " " + v.spacing() : "") + " " + String.join(",", v.homes());
    }

    /**
     * A configured vein type: "<ore> <veins for 4 players> <ore blocks per player> <homes> [pool=bands|list] [deny=biome,...]".
     * pool and deny only matter when ore homes are random (see {@link OreHomes}).
     */
    public static OreVeinType parseVeinType(String line) {
        String[] p = line.trim().split("\\s+");
        if (p.length < 4 || p.length > 6) {
            throw new IllegalArgumentException("vein should be '<ore> <veins for 4 players> <ore blocks per player> <biome,biome,...> [pool=bands|list] [deny=biome,...]': " + line);
        }
        int veins = Integer.parseInt(p[1]), perPlayer = Integer.parseInt(p[2]);
        if (veins < 0 || perPlayer < 0) throw new IllegalArgumentException("vein numbers can't be negative: " + line);
        OreVeinType.Pool pool = OreVeinType.Pool.BANDS;
        List<String> deny = List.of();
        for (int i = 4; i < p.length; i++) {
            String w = p[i].toLowerCase(Locale.ROOT);
            if (w.startsWith("pool=")) {
                pool = switch (w.substring(5)) {
                    case "bands" -> OreVeinType.Pool.BANDS;
                    case "list" -> OreVeinType.Pool.LIST;
                    default -> throw new IllegalArgumentException("pool should be bands or list: " + line);
                };
            } else if (w.startsWith("deny=")) {
                deny = homes(p[i].substring(5));
            } else {
                throw new IllegalArgumentException("'" + p[i] + "' is not pool=... or deny=...: " + line);
            }
        }
        return new OreVeinType(p[0].toLowerCase(Locale.ROOT), homes(p[3]), veins, perPlayer, pool, deny);
    }

    public static String format(OreVeinType v) {
        return v.name() + " " + v.veinsFor4() + " " + v.blocksPerPlayer() + " " + String.join(",", v.homes())
                + (v.pool() == OreVeinType.Pool.LIST ? " pool=list" : "")
                + (v.deny().isEmpty() ? "" : " deny=" + String.join(",", v.deny()));
    }

    public static List<OreVeinType> parseVeinTypes(List<String> lines) {
        return lines.stream().filter(l -> !l.isBlank()).map(PresetText::parseVeinType).toList();
    }

    public static List<String> formatVeinTypes(List<OreVeinType> types) {
        return types.stream().map(PresetText::format).toList();
    }

    private static List<String> homes(String csv) {
        List<String> homes = new ArrayList<>();
        for (String h : csv.split(",")) if (!h.isBlank()) homes.add(biomeId(h.trim()));
        return homes;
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
