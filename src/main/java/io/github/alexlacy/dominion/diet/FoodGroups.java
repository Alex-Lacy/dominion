package io.github.alexlacy.dominion.diet;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.Diet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Which food groups an item is in: data/dominion/diet/food_groups.txt, the config's overrides, then c:foods tags. Both sides. */
public final class FoodGroups {
    private FoodGroups() {}

    private static volatile Diet.Table table = load("");
    private static volatile Map<TagKey<Item>, Set<Diet.Group>> tagKeys = keys(table);

    /** Rebuilds the table with the config's overrides (server start). */
    public static void reload(String overrides) {
        Diet.Table t = load(overrides.replace(';', '\n'));
        table = t;
        tagKeys = keys(t);
    }

    public static Diet.Table table() {
        return table;
    }

    private static Diet.Table load(String overrides) {
        Diet.Table t;
        try (InputStream in = FoodGroups.class.getResourceAsStream("/data/dominion/diet/food_groups.txt")) {
            if (in == null) throw new IOException("food_groups.txt is missing");
            t = Diet.Table.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            Dominion.LOGGER.error("Could not read food groups", e);
            t = Diet.Table.parse("");
        }
        if (!overrides.isBlank()) t.add(overrides, "dietFoodOverrides");
        if (!t.problems().isEmpty()) Dominion.LOGGER.warn("Food group problems: {}", t.problems());
        return t;
    }

    private static Map<TagKey<Item>, Set<Diet.Group>> keys(Diet.Table t) {
        Map<TagKey<Item>, Set<Diet.Group>> m = new LinkedHashMap<>();
        t.tags().forEach((tag, g) -> m.put(TagKey.create(Registries.ITEM, Identifier.parse(tag)), g));
        return m;
    }

    /** The groups of a food (empty for a food in no group), or null if it isn't food or isn't known. */
    public static @Nullable Set<Diet.Group> of(ItemStack stack) {
        if (stack.isEmpty() || stack.get(DataComponents.FOOD) == null) return null;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        Set<Diet.Group> g = table.items().get(id);
        if (g != null) return g;
        for (var e : tagKeys.entrySet()) if (stack.is(e.getKey())) return e.getValue();
        return null;
    }

    /** "Grain, Sweets" or "no food group". */
    public static String describe(Set<Diet.Group> groups) {
        if (groups.isEmpty()) return "no food group";
        return String.join(", ", groups.stream().sorted().map(g -> g.title).toList());
    }
}
