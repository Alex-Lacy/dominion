package io.github.alexlacy.dominion.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The scarcity preset: where each item, ore, crop and animal comes from. Copied from the design audit's
 * preset.json by tools/sync-economy.py into data/dominion/economy/scarcity.txt.
 * A home is a biome id or "band:&lt;name&gt;". Items with no homes are open (obtainable anywhere).
 */
public final class Scarcity {
    private final Map<String, List<String>> items = new LinkedHashMap<>();
    private final Map<String, List<String>> crops = new LinkedHashMap<>();
    private final Map<String, List<String>> animals = new LinkedHashMap<>();
    /** Animals homed for breeding that aren't staple foods (mooshrooms, turtles, frogs and the like). */
    private final Map<String, List<String>> breeders = new LinkedHashMap<>();
    /** Items that come from ore veins: homed in a vein's biomes, but only made where a vein really is. */
    private final java.util.Set<String> oreItems = new java.util.LinkedHashSet<>();
    /** Ore items to the vein that carries them ("vein:redstone" on the line), so goods come from the data, not from names. */
    private final Map<String, String> oreVein = new LinkedHashMap<>();

    /**
     * Ore goods that stay open for drops, loot and trades everywhere: emerald is the villagers' currency, so it is
     * only an ore good for tributes (it comes with the emerald and redstone vein) and for what a claim can make.
     */
    public static final java.util.Set<String> OPEN_LOOT = java.util.Set.of("minecraft:emerald");

    /**
     * Blocks that grow, and the item whose home they follow. Saplings follow their log, azalea grows oak.
     * Pumpkins, melons, cocoa, cane, cactus and bamboo follow their own item.
     */
    public static final Map<String, String> GROWS_AS = Map.ofEntries(
            Map.entry("minecraft:wheat", "minecraft:wheat"),
            Map.entry("minecraft:carrots", "minecraft:carrot"),
            Map.entry("minecraft:potatoes", "minecraft:potato"),
            Map.entry("minecraft:beetroots", "minecraft:beetroot"),
            Map.entry("minecraft:pumpkin_stem", "minecraft:pumpkin"),
            Map.entry("minecraft:attached_pumpkin_stem", "minecraft:pumpkin"),
            Map.entry("minecraft:melon_stem", "minecraft:melon"),
            Map.entry("minecraft:attached_melon_stem", "minecraft:melon"),
            Map.entry("minecraft:sugar_cane", "minecraft:sugar_cane"),
            Map.entry("minecraft:cactus", "minecraft:cactus"),
            Map.entry("minecraft:bamboo", "minecraft:bamboo_block"),
            Map.entry("minecraft:bamboo_sapling", "minecraft:bamboo_block"),
            Map.entry("minecraft:cocoa", "minecraft:cocoa_beans"),
            Map.entry("minecraft:sweet_berry_bush", "minecraft:sweet_berries"),
            Map.entry("minecraft:cave_vines", "minecraft:glow_berries"),
            Map.entry("minecraft:cave_vines_plant", "minecraft:glow_berries"),
            Map.entry("minecraft:sea_pickle", "minecraft:sea_pickle"),
            Map.entry("minecraft:oak_sapling", "minecraft:oak_log"),
            Map.entry("minecraft:birch_sapling", "minecraft:birch_log"),
            Map.entry("minecraft:spruce_sapling", "minecraft:spruce_log"),
            Map.entry("minecraft:jungle_sapling", "minecraft:jungle_log"),
            Map.entry("minecraft:acacia_sapling", "minecraft:acacia_log"),
            Map.entry("minecraft:dark_oak_sapling", "minecraft:dark_oak_log"),
            Map.entry("minecraft:mangrove_propagule", "minecraft:mangrove_log"),
            Map.entry("minecraft:cherry_sapling", "minecraft:cherry_log"),
            Map.entry("minecraft:pale_oak_sapling", "minecraft:pale_oak_log"),
            Map.entry("minecraft:azalea", "minecraft:oak_log"),
            Map.entry("minecraft:flowering_azalea", "minecraft:oak_log"));

    /**
     * Extra homes a growing block has beyond the item it follows. Azalea grows where oak does and also in lush
     * caves, wherever they form (that's where it grows naturally).
     */
    public static final Map<String, List<String>> GROWS_ALSO = Map.of(
            "minecraft:azalea", List.of("minecraft:lush_caves"),
            "minecraft:flowering_azalea", List.of("minecraft:lush_caves"));

    /** The cave biomes, which can be named as homes: a block whose own biome is that cave is at home. */
    public static final java.util.Set<String> CAVE_BIOMES = java.util.Set.of(
            "minecraft:lush_caves", "minecraft:dripstone_caves", "minecraft:deep_dark", "minecraft:sulfur_caves");

    /** Animals whose breeding follows an item they produce. */
    public static final Map<String, String> BREEDS_AS = Map.of(
            "minecraft:bee", "minecraft:honeycomb",
            "minecraft:armadillo", "minecraft:armadillo_scute");

    /**
     * Goods that come from keeping an animal, so they can only be made for good where that animal breeds.
     * Mutton comes from sheep and goats (goats drop 1 to 2 in Dominion).
     */
    public static final Map<String, List<String>> PRODUCED_BY = Map.of(
            "minecraft:leather", List.of("minecraft:cow"),
            "minecraft:white_wool", List.of("minecraft:sheep"),
            "minecraft:mutton", List.of("minecraft:sheep", "minecraft:goat"),
            "minecraft:rabbit_hide", List.of("minecraft:rabbit"),
            "minecraft:feather", List.of("minecraft:chicken"));

    public static Scarcity parse(String text) {
        Scarcity s = new Scarcity();
        int n = 0;
        for (String raw : text.split("\n")) {
            n++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\s+");
            List<String> homes = List.of(f).subList(2, f.length);
            switch (f[0]) {
                case "item" -> s.items.put(f[1], homes);
                case "ore" -> {
                    if (!homes.isEmpty() && homes.get(0).startsWith("vein:")) {
                        s.oreVein.put(f[1], homes.get(0).substring(5));
                        homes = homes.subList(1, homes.size());
                    }
                    s.items.put(f[1], homes);
                    s.oreItems.add(f[1]);
                }
                case "crop" -> s.crops.put(f[1], homes);
                case "animal" -> s.animals.put(f[1], homes);
                case "breeder" -> s.breeders.put(f[1], homes);
                default -> throw new IllegalArgumentException("scarcity line " + n + ": " + line);
            }
        }
        return s;
    }

    /** Homes of an item for drops, loot and trades; null if it's open. */
    public List<String> itemHomes(String item) {
        return items.get(item);
    }

    /** True for an item that comes from an ore vein. */
    public boolean isOre(String item) {
        return oreItems.contains(item);
    }

    /**
     * The vein type (coal, iron, redstone...) whose veins carry this ore item, or null. From the data's vein tag;
     * older lines without one fall back to the vein name inside the item's (raw_iron: iron).
     */
    public @org.jspecify.annotations.Nullable String veinOf(String item, java.util.Collection<String> veinNames) {
        String v = oreVein.get(item);
        if (v != null || !isOre(item)) return v;
        String path = item.substring(item.indexOf(':') + 1);
        for (String n : veinNames) if (path.contains(n)) return n;
        return null;
    }

    /** Each vein type's goods, in data order: redstone carries redstone, redstone_block and emerald. */
    public Map<String, List<String>> veinGoods() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (var e : oreVein.entrySet()) out.computeIfAbsent(e.getValue(), k -> new java.util.ArrayList<>()).add(e.getKey());
        return out;
    }

    /** True for an ore good that drops, comes in loot and trades everywhere (emerald). */
    public static boolean openLoot(String item) {
        return OPEN_LOOT.contains(item);
    }

    /**
     * Where an item can be made for good: its homes, or for an animal's goods (leather, wool, hides, feathers)
     * the homes where that animal breeds. Null if anyone can make it anywhere.
     */
    public List<String> makeHomes(String item) {
        List<String> h = items.get(item);
        if (h != null) return h;
        List<String> animals = PRODUCED_BY.get(item);
        if (animals == null) return null;
        List<String> out = new java.util.ArrayList<>();
        for (String a : animals) {
            List<String> b = breedHomes(a);
            if (b == null) return null;
            for (String x : b) if (!out.contains(x)) out.add(x);
        }
        return out;
    }

    /** Homes of a growing block (crop, plant or sapling id); null if it may grow anywhere. */
    public List<String> growHomes(String block) {
        String item = GROWS_AS.get(block);
        if (item == null) return null;
        List<String> h = crops.get(item);
        if (h == null) h = items.get(item);
        List<String> also = GROWS_ALSO.get(block);
        if (h == null || also == null) return h;
        List<String> out = new java.util.ArrayList<>(h);
        for (String a : also) if (!out.contains(a)) out.add(a);
        return out;
    }

    /** Homes of an animal for breeding; null if it may breed anywhere. */
    public List<String> breedHomes(String entityType) {
        List<String> h = animals.get(entityType);
        if (h == null) h = breeders.get(entityType);
        if (h != null) return h;
        String item = BREEDS_AS.get(entityType);
        return item == null ? null : items.get(item);
    }

    public Map<String, List<String>> items() {
        return Collections.unmodifiableMap(items);
    }

    public Map<String, List<String>> crops() {
        return Collections.unmodifiableMap(crops);
    }

    public Map<String, List<String>> animals() {
        return Collections.unmodifiableMap(animals);
    }

    /** Non-staple animals with breeding homes. */
    public Map<String, List<String>> breeders() {
        return Collections.unmodifiableMap(breeders);
    }

    /**
     * True if a block whose own biome is ownBiome is at home because that biome is a cave named in the homes (a
     * lush cave is home to glow berries wherever it forms). False for null.
     */
    public static boolean caveHome(List<String> homes, @org.jspecify.annotations.Nullable String ownBiome) {
        return homes != null && ownBiome != null && CAVE_BIOMES.contains(ownBiome) && homes.contains(ownBiome);
    }

    /** True if a place with this biome and band is one of the homes (null homes: open, so always true). */
    public static boolean isHome(List<String> homes, String biome, String band) {
        if (homes == null) return true;
        for (String h : homes) {
            if (h.equals(biome) || (band != null && h.equals("band:" + band))) return true;
        }
        return false;
    }
}
