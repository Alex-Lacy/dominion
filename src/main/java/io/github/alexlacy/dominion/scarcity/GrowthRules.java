package io.github.alexlacy.dominion.scarcity;

import io.github.alexlacy.dominion.claims.Claims;
import io.github.alexlacy.dominion.core.Scarcity;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.HomeLocator;
import io.github.alexlacy.dominion.worldgen.ActivePlan;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The growth and breeding lock from the scarcity preset: crops, saplings and plants grow, and animals breed,
 * only in their home biomes or bands. Applies in the overworld of Dominion worlds; the Nether is a commons.
 */
public final class GrowthRules {
    private static @Nullable Scarcity scarcity;
    private static @Nullable HomeLocator locator;
    private static @Nullable ContinentPlan locatorPlan;

    private GrowthRules() {}

    public static Scarcity scarcity() {
        if (scarcity == null) {
            try (InputStream in = GrowthRules.class.getResourceAsStream("/data/dominion/economy/scarcity.txt")) {
                if (in == null) throw new IllegalStateException("scarcity.txt missing from the mod jar");
                scarcity = Scarcity.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return scarcity;
    }

    /** The home locator for the running Dominion world, or null when rules don't apply here. */
    public static @Nullable HomeLocator locator(LevelAccessor level) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null || !(level instanceof Level l) || l.dimension() != Level.OVERWORLD) return null;
        if (locatorPlan != plan) {
            locator = new HomeLocator(plan, Claims.economy());
            locatorPlan = plan;
        }
        return locator;
    }

    public static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    /** Homes of a growing block, or null if it grows anywhere. */
    public static @Nullable List<String> growHomes(BlockState state) {
        return scarcity().growHomes(id(state));
    }

    public static boolean mayGrow(LevelAccessor level, BlockPos pos, BlockState state) {
        HomeLocator loc = locator(level);
        return loc == null || loc.isHome(growHomes(state), pos.getX(), pos.getZ());
    }

    /** Saplings and azaleas: the block at pos is still the sapling when the tree is about to grow. */
    public static boolean mayGrowFeature(LevelAccessor level, BlockPos pos) {
        return mayGrow(level, pos, level.getBlockState(pos));
    }

    public static boolean mayBreed(LevelAccessor level, BlockPos pos, EntityType<?> type) {
        HomeLocator loc = locator(level);
        return loc == null || loc.isHome(scarcity().breedHomes(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()), pos.getX(), pos.getZ());
    }

    /** Babies that hatch from eggs or spawn rather than from Animal breeding: turtles, tadpoles, sniffers. Open for now. */
    /**
     * A baby animal of a homed kind that didn't come from breeding: a chick from a thrown egg, a turtle,
     * frog (tadpole growing up is separate) or sniffer hatching, or a spawn egg used on an adult. Breeding is
     * already checked by BabyEntitySpawnEvent; these get the same home rule when they join the world.
     */
    public static boolean isEggHatchling(Entity entity) {
        return entity instanceof net.minecraft.world.entity.animal.Animal a && a.isBaby()
                && scarcity().breedHomes(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()) != null;
    }

    private static final String[][] ORES = {{"minecraft:coal", "coal"}, {"minecraft:raw_iron", "iron"}, {"minecraft:raw_copper", "copper"},
            {"minecraft:raw_gold", "gold"}, {"minecraft:redstone", "redstone"}, {"minecraft:lapis_lazuli", "lapis"}, {"minecraft:diamond", "diamonds"}};

    /**
     * What's at home at x, z, for scouting: biome and band, the staple crops that grow and animals that breed,
     * and the ores whose veins lie in this biome. Null outside Dominion worlds.
     */
    public static @Nullable String describePlace(LevelAccessor level, double x, double z) {
        HomeLocator loc = locator(level);
        if (loc == null) return null;
        var place = loc.at(x, z);
        Scarcity s = scarcity();
        List<String> grows = new java.util.ArrayList<>(), breeds = new java.util.ArrayList<>(), ores = new java.util.ArrayList<>();
        s.crops().forEach((item, homes) -> { if (Scarcity.isHome(homes, place.biome(), place.band())) grows.add(Claims.shortName(item)); });
        s.animals().forEach((a, homes) -> { if (Scarcity.isHome(homes, place.biome(), place.band())) breeds.add(Claims.shortName(a)); });
        for (String[] o : ORES) {
            if (Scarcity.isHome(s.itemHomes(o[0]), place.biome(), place.band())) ores.add(o[1]);
        }
        return Claims.shortName(place.biome()) + " (" + place.band() + " lands). Crops: " + (grows.isEmpty() ? "none" : String.join(", ", grows))
                + ". Animals: " + (breeds.isEmpty() ? "none" : String.join(", ", breeds))
                + ". Ore veins: " + (ores.isEmpty() ? "none" : String.join(", ", ores)) + ".";
    }

    /** A plain-words list of homes, for messages: "temperate lands, savanna". */
    public static String describe(List<String> homes) {
        StringBuilder sb = new StringBuilder();
        for (String h : homes) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(h.startsWith("band:") ? h.substring(5) + " lands" : Claims.shortName(h));
        }
        return sb.toString();
    }
}
