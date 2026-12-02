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

    /**
     * A baby animal of a homed kind that didn't come from breeding: a chick from a thrown egg, a turtle
     * or sniffer hatching (frogs are locked when the tadpole grows up), or a spawn egg used on an adult. Breeding is
     * already checked by BabyEntitySpawnEvent; these get the same home rule when they join the world.
     */
    public static boolean isEggHatchling(Entity entity) {
        return entity instanceof net.minecraft.world.entity.animal.Animal a && a.isBaby()
                && scarcity().breedHomes(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()) != null;
    }

    /** An animal of a kind with a breeding home: its wild respawns follow the same home rule as breeding. */
    public static boolean respawnsOnlyAtHome(Entity entity) {
        return entity instanceof net.minecraft.world.entity.animal.Animal
                && scarcity().breedHomes(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()) != null;
    }

    private static final String[][] ORES = {{"coal", "coal"}, {"iron", "iron"}, {"copper", "copper"},
            {"gold", "gold"}, {"redstone", "redstone"}, {"lapis", "lapis"}, {"diamond", "diamonds"}};

    /**
     * What's at home at x, z, for scouting: biome and band, the staple crops that grow and animals that breed
     * there, and the ore veins that actually reach this spot (not every vein of the biome: a biome's veins sit at
     * a few places in its region). Null outside Dominion worlds.
     */
    public static @Nullable String describePlace(LevelAccessor level, double x, double z) {
        HomeLocator loc = locator(level);
        if (loc == null) return null;
        var place = loc.at(x, z);
        List<String> here = veinsWithin(x, z, x, z);
        return Claims.shortName(place.biome()) + " (" + place.band() + " lands). " + staples(place)
                + " Ore veins here: " + (here.isEmpty() ? "none" : String.join(", ", here)) + ".";
    }

    /**
     * The same for a whole cell (block box x0..x1, z0..z1), whose ground can span two biome regions: each biome in
     * it with its share and what grows and breeds there, then the ore veins that reach into the cell.
     */
    public static @Nullable String describeCell(LevelAccessor level, java.util.Map<String, Integer> biomes, double x0, double z0, double x1, double z1) {
        HomeLocator loc = locator(level);
        if (loc == null) return null;
        int total = biomes.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder sb = new StringBuilder();
        var sorted = biomes.entrySet().stream().sorted(java.util.Map.Entry.<String, Integer>comparingByValue().reversed()).toList();
        for (var e : sorted) {
            int pct = total == 0 ? 100 : (int) Math.round(100.0 * e.getValue() / total);
            if (pct < 5) continue;
            HomeLocator.Place place = loc.placeOf(e.getKey());
            if (place == null) continue; // a river or beach strip: farmed by the region around it
            if (sorted.size() > 1) sb.append(Claims.shortName(e.getKey())).append(" (").append(pct).append("%): ");
            sb.append(staples(place)).append('\n');
        }
        List<String> ores = veinsWithin(x0, z0, x1, z1);
        sb.append("Ore veins in this cell: ").append(ores.isEmpty() ? "none" : String.join(", ", ores)).append('.');
        return sb.toString();
    }

    private static String staples(HomeLocator.Place place) {
        Scarcity s = scarcity();
        List<String> grows = new java.util.ArrayList<>(), breeds = new java.util.ArrayList<>();
        s.crops().forEach((item, homes) -> { if (Scarcity.isHome(homes, place.biome(), place.band())) grows.add(Claims.shortName(item)); });
        s.animals().forEach((a, homes) -> { if (Scarcity.isHome(homes, place.biome(), place.band())) breeds.add(Claims.shortName(a)); });
        List<String> others = new java.util.ArrayList<>();
        s.breeders().forEach((a, homes) -> { if (Scarcity.isHome(homes, place.biome(), place.band())) others.add(Claims.shortName(a)); });
        return "Crops: " + (grows.isEmpty() ? "none" : String.join(", ", grows)) + ". Animals: " + (breeds.isEmpty() ? "none" : String.join(", ", breeds)) + "."
                + (others.isEmpty() ? "" : " Also breeds here: " + String.join(", ", others) + ".");
    }

    /** Ores whose planned vein (centre and radius, from the world's plan) reaches into the box x0..x1, z0..z1. */
    public static List<String> veinsWithin(double x0, double z0, double x1, double z1) {
        List<String> out = new java.util.ArrayList<>();
        var plan = io.github.alexlacy.dominion.worldgen.ActivePlan.get();
        if (plan == null) return out;
        for (var v : plan.config().veins()) {
            var chunks = plan.veinChunks().get(v.name());
            if (chunks == null) continue;
            for (long c : chunks) {
                double cx = io.github.alexlacy.dominion.planner.ContinentPlan.unpackX(c) * 16 + 8, cz = io.github.alexlacy.dominion.planner.ContinentPlan.unpackZ(c) * 16 + 8;
                double dx = Math.max(0, Math.max(x0 - cx, cx - x1)), dz = Math.max(0, Math.max(z0 - cz, cz - z1));
                if (dx * dx + dz * dz <= (double) v.radius() * v.radius()) {
                    out.add(oreName(v.name()));
                    break;
                }
            }
        }
        return out;
    }

    /** How many ore veins have their centre in the block box x0..x1, z0..z1. */
    public static int veinCentresWithin(double x0, double z0, double x1, double z1) {
        var plan = io.github.alexlacy.dominion.worldgen.ActivePlan.get();
        if (plan == null) return 0;
        int n = 0;
        for (var chunks : plan.veinChunks().values()) {
            for (long c : chunks) {
                double cx = io.github.alexlacy.dominion.planner.ContinentPlan.unpackX(c) * 16 + 8, cz = io.github.alexlacy.dominion.planner.ContinentPlan.unpackZ(c) * 16 + 8;
                if (cx >= x0 && cx <= x1 && cz >= z0 && cz <= z1) n++;
            }
        }
        return n;
    }

    private static String oreName(String vein) {
        for (String[] o : ORES) if (o[0].equals(vein)) return o[1];
        return vein;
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
