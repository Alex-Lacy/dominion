package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.planner.ContinentPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Can every vanilla advancement still be earned in this Dominion world? The world-dependent ones need biomes
 * (Adventuring Time, and the mobs and items that live in them) and structures (trims, sherds, sniffer eggs,
 * Monsters Hunted). This samples the world's biomes over land, sea and underground, and looks for each needed
 * structure the way an explorer map or /locate would.
 */
public final class AdvancementAudit {
    private AdvancementAudit() {}

    /** Adventuring Time's biome list in 26.3 (from the vanilla advancement file). */
    static final List<String> ADVENTURING_TIME = List.of("badlands", "bamboo_jungle", "beach", "birch_forest", "cherry_grove", "cold_ocean",
            "dappled_forest", "dark_forest", "deep_cold_ocean", "deep_dark", "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean", "desert",
            "dripstone_caves", "eroded_badlands", "flower_forest", "forest", "frozen_ocean", "frozen_peaks", "frozen_river", "grove", "ice_spikes",
            "jagged_peaks", "jungle", "lukewarm_ocean", "lush_caves", "mangrove_swamp", "meadow", "mushroom_fields", "ocean", "old_growth_birch_forest",
            "old_growth_pine_taiga", "old_growth_spruce_taiga", "pale_garden", "plains", "river", "savanna", "savanna_plateau", "snowy_beach",
            "snowy_plains", "snowy_slopes", "snowy_taiga", "sparse_jungle", "stony_peaks", "stony_shore", "sulfur_caves", "sunflower_plains", "swamp",
            "taiga", "warm_ocean", "windswept_forest", "windswept_gravelly_hills", "windswept_hills", "windswept_savanna", "wooded_badlands");

    /** Structures advancements need, and what for. */
    static final String[][] STRUCTURES = {
            {"ancient_city", "silence and ward trims, Sneak 100, darkness"},
            {"mansion", "vex trim, evokers for Monsters Hunted"},
            {"monument", "tide trim, elder guardian"},
            {"trial_chambers", "Minecraft: Trial(s) Edition, breeze, vaults, mace"},
            {"trail_ruins", "wayfinder trim, sherds"},
            {"ocean_ruin_warm", "sniffer egg, sherds"},
            {"ocean_ruin_cold", "sherds"},
            {"desert_pyramid", "sherds, dune trim"},
            {"jungle_pyramid", "wild trim"},
            {"pillager_outpost", "bad omen, raids, allay, sentry trim"},
            {"swamp_hut", "black cat, witch"},
            {"igloo", "zombie villager to cure"},
            {"shipwreck", "coast trim, treasure maps"},
            {"buried_treasure", "heart of the sea: conduit power"},
            {"village_plains", "trades, cats, raids"},
            {"village_desert", "trades"},
            {"village_snowy", "trades"},
    };

    public static boolean run(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        boolean ok = true;
        // Biomes, from the biome source itself, over the whole square holding the continent and its sea.
        var src = level.getChunkSource().getGenerator().getBiomeSource();
        if (!(src instanceof DominionBiomeSource source)) {
            out.append("advancements: not a Dominion world\n");
            return false;
        }
        var resolver = source.createUncachedResolver(level.getChunkSource().randomState());
        Set<String> seen = new TreeSet<>();
        int half = (int) (plan.continentRadius() * 1.5);
        for (int x = -half; x <= half; x += 24) {
            for (int z = -half; z <= half; z += 24) {
                for (int y : new int[] {200, 120, 80, 64, 50, 30, 10, -10, -30, -50}) {
                    seen.add(resolver.getNoiseBiome(x >> 2, y >> 2, z >> 2).getRegisteredName().replace("minecraft:", ""));
                }
            }
        }
        List<String> missingBiomes = new ArrayList<>();
        for (String b : ADVENTURING_TIME) if (!seen.contains(b)) missingBiomes.add(b);
        out.append("advancements: Adventuring Time biomes found ").append(ADVENTURING_TIME.size() - missingBiomes.size()).append(" of ")
                .append(ADVENTURING_TIME.size()).append(missingBiomes.isEmpty() ? "" : ", MISSING " + missingBiomes).append('\n');
        if (!missingBiomes.isEmpty()) ok = false;

        // Structures, searched like /locate from the centre.
        var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        var generator = level.getChunkSource().getGenerator();
        List<String> found = new ArrayList<>(), missing = new ArrayList<>();
        for (String[] s : STRUCTURES) {
            var holder = structures.get(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace(s[0])));
            if (holder.isEmpty()) {
                missing.add(s[0] + " (not in this version)");
                continue;
            }
            var hit = generator.findNearestMapStructure(level, HolderSet.direct(holder.get()), new BlockPos(0, 64, 0), 60, false);
            boolean inWorld = hit != null && Math.hypot(hit.getFirst().getX(), hit.getFirst().getZ()) < half * 1.2;
            if (inWorld) {
                // /locate skips exclusion zones; generation does not. Check the chunk would really generate it.
                var state = level.getChunkSource().getGeneratorState();
                int cx = hit.getFirst().getX() >> 4, cz = hit.getFirst().getZ() >> 4;
                boolean generates = false;
                for (var placement : state.getPlacementsForStructure(holder.get())) {
                    if (placement.isStructureChunk(state, cx, cz)) generates = true;
                }
                if (!generates) {
                    missing.add(s[0] + " (located but blocked at generation: " + s[1] + ")");
                    continue;
                }
            }
            if (inWorld) found.add(s[0] + " at " + hit.getFirst().getX() + ", " + hit.getFirst().getZ());
            else missing.add(s[0] + " (" + s[1] + ")");
        }
        out.append("advancements: structures found: ").append(String.join("; ", found)).append('\n');
        if (!missing.isEmpty()) {
            out.append("advancements: structures MISSING: ").append(String.join("; ", missing)).append('\n');
            ok = false;
        }
        return ok;
    }
}
