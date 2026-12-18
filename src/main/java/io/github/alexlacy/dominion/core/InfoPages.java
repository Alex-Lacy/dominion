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
                + "and from your third claim some of the price is goods you can't make on your own land but another player can, so trade with your neighbours.");
        add(pages, "dominion:outpost_stone", "Founds a second, separate territory away from your own land, like a Founding Stone. Late-game: crafted from echo shards, end stone, "
                + "netherite and a nether star.");
        add(pages, "dominion:founding_stone", "Your first 9 cells belong to the Founding Altar and can't be bought or sold. Keep the altar standing in them: "
                + "if it stays down for over 2 days, your land falls away one cell a day.");
        add(pages, "dominion:land_deed", "Ownership of one bought cell. Every cell you pay for comes with its deed (at a claim table, in its deed tray). "
                + "Whoever right-clicks with it owns the cell. Destroy it and the cell goes back to the wilderness. A carried deed always drops when you die.");
        add(pages, "dominion:dowsing_rod", "Use it and pillars of light rise over every ore vein within 192 blocks for 20 seconds, seen only by you. "
                + "It doesn't say which ore. The world's ancient city (sculk souls) and strongholds (purple) show in darker pillars of their own. Breaks after 12 uses. Every settler gets one; craft another from sticks and a copper ingot.");
        add(pages, "dominion:trading_post", "Set it anywhere in your land (or on its border, if the server asks for that). You and one visitor each put goods on your own side and press Accept; "
                + "when both accept, the sides swap. Any change takes both accepts back.");
        add(pages, "dominion:treaty_table", "Set it in your land. Put in paper, pick the tier and write terms; when you and your guest both sign, "
                + "you each get a copy and the guest gets those rights in your land only. Destroy either copy and the treaty is void.");
        add(pages, "dominion:treaty", "A signed treaty: the host grants the guest a tier in the host's land. Passage: wooden doors and gates. "
                + "Trust: also buttons, levers and chests. Alliance: everything, including building. If either copy is destroyed, it's void.");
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
        for (var e : concat(scarcity.animals(), scarcity.breeders()).entrySet()) {
            add(pages, e.getKey() + "_spawn_egg", "Dominion worlds: " + name(e.getKey()) + "s only breed in " + homes(e.getValue()) + ".");
        }
        for (TokenMobs.Token t : tokens.tokens()) {
            if (!t.natural()) {
                String parent = tokens.tokens().stream().filter(o -> t.id().equals(o.split())).map(o -> name(o.id())).findFirst().orElse("another token mob");
                add(pages, "dominion:" + t.id() + "_spawn_egg", "Crumbles out of a " + parent + " when it dies. Doesn't count toward Trophy Hunter.");
                continue;
            }
            add(pages, "dominion:" + t.id() + "_spawn_egg", "Biome token mob of the " + name(t.biome()) + ": now and then a " + name(t.base())
                    + " spawning there is this instead. Tougher than usual; killing one counts toward the Trophy Hunter victory point.");
        }
        return pages;
    }

    private static Map<String, List<String>> concat(Map<String, List<String>> a, Map<String, List<String>> b) {
        Map<String, List<String>> m = new java.util.LinkedHashMap<>(a);
        m.putAll(b);
        return m;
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
