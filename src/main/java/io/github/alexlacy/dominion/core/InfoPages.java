package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The text of Dominion's recipe-viewer info pages (JEI), by item id: what the Dominion items do, which
 * biomes a home-only item, crop or animal belongs to, and where each token mob lives. Plain data so it can
 * be tested without the game; the JEI plugin only turns it into item stacks and text components.
 */
public final class InfoPages {
    private InfoPages() {}

    public static final Map<String, String> SEEDS = Map.of(
            "minecraft:wheat", "minecraft:wheat_seeds", "minecraft:beetroot", "minecraft:beetroot_seeds",
            "minecraft:melon", "minecraft:melon_seeds", "minecraft:pumpkin", "minecraft:pumpkin_seeds");

    public static Map<String, List<String>> build(Scarcity scarcity, TokenMobs tokens) {
        Map<String, List<String>> pages = new LinkedHashMap<>();
        add(pages, "dominion:founding_stone", "Founds your territory: use it on the ground where you want to live. "
                + "You get 3 x 3 cells around it and a Founding Altar marks its heart. Territories must start a set distance apart.");
        add(pages, "dominion:claim_table", "Right-click to open a map of the cells around you. Pick a cell to see its biome, owner and price; "
                + "pay for land next to yours from the table, using items in your inventory and in your containers beside it.");
        add(pages, "dominion:claim_table", "Land prices are paid in goods. The price rises a little with each cell you claim, filling a gap in your border is cheaper, "
                + "and some of the price must come from biomes you don't own, so trade with your neighbours.");
        add(pages, "dominion:outpost_stone", "Founds a second, separate territory away from your own land, like a Founding Stone. Late-game: crafted from echo shards, end stone, "
                + "netherite and a nether star.");
        add(pages, "dominion:land_deed", "Hands one of your cells to another player. Write one with /claim deed (costs a sheet of paper) while standing in the cell; "
                + "whoever uses it takes the cell, anywhere on the map. A carried deed always drops when you die, so deeds can be stolen.");
        add(pages, "dominion:treaty", "An agreement between two players. Write one with /treaty write <player> <tier> (a sheet of paper); it takes effect when "
                + "the other player uses it to sign. Passage: wooden doors and gates. Trust: also buttons, levers and chests. Alliance: everything, including building.");
        add(pages, "dominion:siege_standard", "Contest land: plant it in a cell of someone else's land that shares an edge with yours. If it still stands after "
                + "20 minutes (siegeMinutes) with the defender or an Alliance ally online, the cell is yours. Anyone can break it. No sieges across a treaty.");
        for (var e : scarcity.items().entrySet()) {
            String homes = homes(e.getValue());
            if (homes.isEmpty()) continue;
            boolean crop = scarcity.crops().containsKey(e.getKey());
            add(pages, e.getKey(), "Dominion worlds: only found (gathered, looted or traded) in " + homes + ". Elsewhere, trade for it.");
            if (crop) {
                String grows = "Dominion worlds: only grows in " + homes(scarcity.crops().get(e.getKey())) + ".";
                add(pages, e.getKey(), grows);
                String seed = SEEDS.get(e.getKey());
                if (seed != null) add(pages, seed, grows);
            }
        }
        for (var e : scarcity.crops().entrySet()) {
            if (scarcity.items().containsKey(e.getKey())) continue;
            add(pages, e.getKey(), "Dominion worlds: only grows in " + homes(e.getValue()) + ".");
        }
        for (var e : scarcity.animals().entrySet()) {
            add(pages, e.getKey() + "_spawn_egg", "Dominion worlds: " + name(e.getKey()) + "s only breed in " + homes(e.getValue()) + ".");
        }
        for (TokenMobs.Token t : tokens.tokens()) {
            add(pages, "dominion:" + t.id() + "_spawn_egg", "Biome token mob of the " + name(t.biome()) + ": now and then a " + name(t.base())
                    + " spawning there is this instead. Tougher than usual; killing one counts toward the Trophy Hunter victory point.");
        }
        return pages;
    }

    private static void add(Map<String, List<String>> pages, String item, String text) {
        pages.computeIfAbsent(item, k -> new ArrayList<>()).add(text);
    }

    static String name(String id) {
        return id.replace("minecraft:", "").replace('_', ' ');
    }

    /** "band:temperate, minecraft:savanna" as "temperate lands and savanna". */
    static String homes(List<String> homes) {
        List<String> words = new ArrayList<>();
        for (String h : homes) words.add(h.startsWith("band:") ? h.substring(5) + " lands" : name(h));
        if (words.size() <= 1) return String.join("", words);
        return String.join(", ", words.subList(0, words.size() - 1)) + " and " + words.get(words.size() - 1);
    }
}
