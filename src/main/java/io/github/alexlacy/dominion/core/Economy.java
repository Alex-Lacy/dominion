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
