package dominion.worldgen;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Tin goods (raw tin, ingot, block, nugget) are listed in the economy under Dominion Helper's ids. With another tin
 * mod instead, each is matched by its {@code c:} tag, and the economy uses that mod's item.
 */
public final class TinItems {
    private TinItems() {}

    /** Dominion Helper's id for each good, and the tag another mod's item would carry. */
    private static final Map<String, String> TAGS = Map.of(
            "dominionhelper:raw_tin", "c:raw_materials/tin",
            "dominionhelper:tin_ingot", "c:ingots/tin",
            "dominionhelper:tin_block", "c:storage_blocks/tin",
            "dominionhelper:tin_nugget", "c:nuggets/tin");

    /** Economy id to the item to use in its place, for each tin good Dominion Helper doesn't provide here. */
    public static Map<String, String> aliases() {
        Map<String, String> out = new LinkedHashMap<>();
        for (var e : TAGS.entrySet()) {
            if (BuiltInRegistries.ITEM.containsKey(Identifier.parse(e.getKey()))) continue;
            TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(e.getValue()));
            for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
                out.put(e.getKey(), BuiltInRegistries.ITEM.getKey(h.value()).toString());
                break;
            }
        }
        return out;
    }

    /**
     * The economy's id for an item: its own registry id, except that another mod's tin goods (by their {@code c:}
     * tags) answer as Dominion Helper's, which is how the scarcity rules list them. For home-only loot and trades.
     */
    public static String economyId(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (id.startsWith("dominionhelper:")) return id;
        var holder = item.builtInRegistryHolder();
        for (var e : TAGS.entrySet()) {
            if (holder.is(TagKey.create(Registries.ITEM, Identifier.parse(e.getValue())))) return e.getKey();
        }
        return id;
    }
}
