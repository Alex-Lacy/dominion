package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Item values (VP) and each biome's tribute list, copied from the design audit by tools/sync-economy.py into
 * data/dominion/economy/economy.txt. Plain text so the Minecraft-free tests can read it.
 */
public final class Economy {
    public record Biome(String id, String band, String kind, double weight, List<String> tribute) {
        public boolean claimable() {
            return !kind.equals("sea");
        }
    }

    /** How a VP price is split into item slots. */
    public record Slots(int qtyMin, int qtySoftMax, int crateSize, int maxSlots, double minSlotVp) {}

    private final Map<String, Double> vp = new LinkedHashMap<>();
    private final Map<String, Boolean> finite = new LinkedHashMap<>();
    private final Map<String, Biome> biomes = new LinkedHashMap<>();
    private Slots slots = new Slots(8, 256, 576, 4, 0.4);
    /** This world's vein goods (vein type to its items), when built by {@link #withOreTributes}; empty for the static table. */
    private final Map<String, List<String>> veinGoods = new LinkedHashMap<>();

    /** A biome with fewer distinct resources than this is thin: it carries only part of its share of a price. */
    public static final int THIN_BELOW = 3;

    /** The vein types a world can have, for telling ore goods apart in the static table (tin only with a tin mod). */
    public static final List<String> ORES = List.of("coal", "iron", "copper", "gold", "redstone", "lapis", "diamond", "tin");

    /**
     * Items that come from the same source as another, so a biome asking for both still has one resource: snow,
     * sheep, bees, gravel and ice. All of one ore's goods are one resource too (see {@link #resource}).
     */
    public static final Map<String, String> SAME_SOURCE = Map.of(
            "minecraft:snowball", "minecraft:snow_block",
            "minecraft:white_wool", "minecraft:mutton",
            "minecraft:honey_bottle", "minecraft:honeycomb",
            "minecraft:flint", "minecraft:gravel",
            "minecraft:packed_ice", "minecraft:ice",
            "minecraft:blue_ice", "minecraft:ice");

    public static Economy parse(String text) {
        Economy e = new Economy();
        int lineNo = 0;
        for (String raw : text.split("\n")) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\s+");
            try {
                switch (f[0]) {
                    case "item" -> {
                        e.vp.put(f[1], Double.parseDouble(f[2]));
                        e.finite.put(f[1], f.length > 3 && f[3].equals("finite"));
                    }
                    case "biome" -> {
                        List<String> trib = f[5].equals("-") ? List.of() : List.of(f[5].split(","));
                        e.biomes.put(f[1], new Biome(f[1], f[2], f[3], Double.parseDouble(f[4]), trib));
                    }
                    case "slot" -> e.slots = new Slots(Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]),
                            Integer.parseInt(f[4]), Double.parseDouble(f[5]));
                    default -> throw new IllegalArgumentException("unknown entry " + f[0]);
                }
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("economy line " + lineNo + ": " + line + " (" + ex.getMessage() + ")", ex);
            }
        }
        return e;
    }

    public double vp(String item) {
        Double v = vp.get(item);
        if (v == null) throw new IllegalArgumentException("no value for " + item);
        return v;
    }

    public boolean hasItem(String item) {
        return vp.containsKey(item);
    }

    public boolean finite(String item) {
        return finite.getOrDefault(item, false);
    }

    public Biome biome(String id) {
        return biomes.get(id);
    }

    public Map<String, Biome> biomes() {
        return Collections.unmodifiableMap(biomes);
    }

    public Slots slots() {
        return slots;
    }

    /** Average biome weight over these biome samples; unknown biomes (rivers, beaches) count as 1. */
    public double weight(String biome) {
        Biome b = biomes.get(biome);
        return b == null ? 1.0 : b.weight();
    }

    /**
     * True if the item is one of an ore's goods as the tribute lists name them: raw_iron, iron_ingot,
     * iron_block, coal, lapis_lazuli, diamond_block... (the bare ore name, raw_ before it, or _ingot, _block,
     * _lazuli, _nugget after it).
     */
    public static boolean oreGood(String item, String ore) {
        String path = item.substring(item.indexOf(':') + 1);
        return path.matches("(raw_)?" + java.util.regex.Pattern.quote(ore) + "(_ingot|_block|_lazuli|_nugget)?");
    }

    /**
     * This table for one world: ore goods come out of every biome's tribute list, and go back in only for
     * biomes that hold a placed vein of that ore here. Where ores go changes from world to world, so the static
     * lists can't know; a claim must never ask for iron from badlands with no iron.
     *
     * @param veinBiomes ore name (coal, iron...) to the biomes holding its veins in this world, in order
     */
    /**
     * This table with some items renamed (each key becomes its value), for goods another mod provides under its own
     * ids: tin from a tin mod other than Dominion Helper. Values, tribute lists and vein goods all follow.
     */
    public Economy withAliases(Map<String, String> aliases) {
        if (aliases.isEmpty()) return this;
        java.util.function.UnaryOperator<String> to = id -> aliases.getOrDefault(id, id);
        Economy e = new Economy();
        e.slots = slots;
        vp.forEach((k, v) -> e.vp.put(to.apply(k), v));
        finite.forEach((k, v) -> e.finite.put(to.apply(k), v));
        for (Biome b : biomes.values()) {
            e.biomes.put(b.id(), new Biome(b.id(), b.band(), b.kind(), b.weight(), b.tribute().stream().map(to).toList()));
        }
        veinGoods.forEach((k, v) -> e.veinGoods.put(k, v.stream().map(to).toList()));
        return e;
    }

    /**
     * The table for one world: as {@link #withOreTributes(Map, Map)}, with every ore the world has no veins of (switched
     * off when it was made, or tin without a tin mod) counted as placed nowhere, so its goods leave every tribute.
     *
     * @param placed ore name to the biomes holding its veins, for the ores this world has
     */
    public Economy forWorld(Map<String, List<String>> placed, Map<String, List<String>> dataGoods) {
        Map<String, List<String>> veins = new LinkedHashMap<>(placed);
        for (String ore : ORES) veins.putIfAbsent(ore, List.of());
        for (String ore : dataGoods.keySet()) veins.putIfAbsent(ore, List.of());
        return withOreTributes(veins, dataGoods);
    }

    public Economy withOreTributes(Map<String, List<String>> veinBiomes) {
        return withOreTributes(veinBiomes, Map.of());
    }

    /**
     * As above, with each vein type's goods given by the scarcity data (its ore lines), so a vein can carry goods
     * whose names don't say so: the redstone vein carries emerald. A vein type the data doesn't list falls back to
     * the goods its name matches in the static lists.
     *
     * @param dataGoods vein type to its goods, from {@link Scarcity#veinGoods()}
     */
    public Economy withOreTributes(Map<String, List<String>> veinBiomes, Map<String, List<String>> dataGoods) {
        // Each ore's goods: from the data, or in the order the static lists first name them.
        Map<String, List<String>> goods = new LinkedHashMap<>();
        for (String ore : veinBiomes.keySet()) {
            List<String> g = new ArrayList<>();
            List<String> listed = dataGoods.get(ore);
            if (listed != null) {
                for (String t : listed) if (hasItem(t) && !g.contains(t)) g.add(t);
            } else {
                for (Biome b : biomes.values()) for (String t : b.tribute()) if (oreGood(t, ore) && !g.contains(t)) g.add(t);
            }
            goods.put(ore, g);
        }
        Economy e = new Economy();
        e.veinGoods.putAll(goods);
        e.vp.putAll(vp);
        e.finite.putAll(finite);
        e.slots = slots;
        for (Biome b : biomes.values()) {
            List<String> trib = new ArrayList<>();
            for (String t : b.tribute()) {
                boolean ore = false;
                for (var g : goods.entrySet()) if (oreGood(t, g.getKey()) || g.getValue().contains(t)) ore = true;
                if (!ore) trib.add(t);
            }
            for (var en : veinBiomes.entrySet()) {
                boolean holds = false;
                for (String vb : en.getValue()) if ((vb.contains(":") ? vb : "minecraft:" + vb).equals(b.id())) holds = true;
                if (holds) for (String t : goods.get(en.getKey())) if (!trib.contains(t)) trib.add(t);
            }
            e.biomes.put(b.id(), new Biome(b.id(), b.band(), b.kind(), b.weight(), List.copyOf(trib)));
        }
        return e;
    }

    /** The vein type whose goods include this item here, or null. */
    public @org.jspecify.annotations.Nullable String oreOf(String item) {
        for (var e : veinGoods.entrySet()) if (e.getValue().contains(item)) return e.getKey();
        for (String o : ORES) if (oreGood(item, o)) return o;
        return null;
    }

    /** The source an item comes from: "vein:iron" for any iron good, snow_block for a snowball, else the item. */
    public String resource(String item) {
        String ore = oreOf(item);
        if (ore != null) return "vein:" + ore;
        return SAME_SOURCE.getOrDefault(item, item);
    }

    /** Distinct resources a biome's tribute list draws on (0 for an unknown biome). */
    public int resources(String biome) {
        Biome b = biomes.get(biome);
        if (b == null) return 0;
        return (int) b.tribute().stream().filter(t -> hasItem(t) && !finite(t)).map(this::resource).distinct().count();
    }

    /** Distinct resources of a biome's list with every ore good left out: what it has when no vein lands there. */
    public int resourcesWithoutVeins(String biome) {
        Biome b = biomes.get(biome);
        if (b == null) return 0;
        return (int) b.tribute().stream().filter(t -> hasItem(t) && !finite(t) && oreOf(t) == null).map(this::resource).distinct().count();
    }

    private static volatile java.util.Set<String> thin;
    private static volatile Map<String, Integer> richness;

    /**
     * How many distinct resources each land biome of the mod's own table has without veins (fewer is thinner), read
     * once from data/dominion/economy/economy.txt on the classpath; empty if it isn't there.
     */
    public static Map<String, Integer> richness() {
        Map<String, Integer> r = richness;
        if (r != null) return r;
        Map<String, Integer> out = new java.util.TreeMap<>();
        try (java.io.InputStream in = Economy.class.getResourceAsStream("/data/dominion/economy/economy.txt")) {
            if (in != null) {
                Economy e = parse(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                for (Biome b : e.biomes.values()) if (b.claimable()) out.put(b.id(), e.resourcesWithoutVeins(b.id()));
            }
        } catch (java.io.IOException ex) {
            // No table: every biome alike.
        }
        richness = Map.copyOf(out);
        return richness;
    }

    /**
     * Land biomes of the mod's own table that are thin when no vein lands there (stony peaks: sheep and goats only).
     * Read once from data/dominion/economy/economy.txt on the classpath; empty if it isn't there.
     */
    public static java.util.Set<String> thinBiomes() {
        java.util.Set<String> t = thin;
        if (t != null) return t;
        java.util.Set<String> out = new java.util.TreeSet<>();
        richness().forEach((id, n) -> { if (n < THIN_BELOW) out.add(id); });
        thin = java.util.Set.copyOf(out);
        return thin;
    }

    /** Problems with the table: tribute items without a value, finite items in tribute lists. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        for (Biome b : biomes.values()) {
            for (String t : b.tribute()) {
                if (!vp.containsKey(t)) out.add(b.id() + " pays in " + t + ", which has no value");
                else if (finite(t)) out.add(b.id() + " pays in finite item " + t);
            }
            if (b.claimable() && b.tribute().isEmpty()) out.add(b.id() + " has no tribute list");
        }
        return out;
    }
}
