package io.github.alexlacy.dominion.gametest;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.worldgen.DominionBiomeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.presets.WorldPreset;

/**
 * The Dominion world type, exactly as the game read it from the data pack (the object the Create World screen and
 * a new world use), knows every biome its plan can name. Before 0.2.0-beta.38 the biome source looked its biomes up
 * while the game was still loading the biome registry in parallel, so about half of them (oceans and rivers among
 * them) were missing and generated as plains: plains villages on deep ocean, and land that didn't match the map.
 */
final class WorldgenGameTests {
    private WorldgenGameTests() {}

    static void presetKnowsEveryPlanBiome(GameTestHelper helper) {
        WorldPreset preset = helper.getLevel().registryAccess().lookupOrThrow(Registries.WORLD_PRESET)
                .getValueOrThrow(ResourceKey.create(Registries.WORLD_PRESET, Identifier.fromNamespaceAndPath(Dominion.MODID, "supercontinent")));
        var overworld = preset.overworld().orElse(null);
        DominionGameTests.check(helper, overworld != null, "dominion:supercontinent has no overworld");
        DominionGameTests.check(helper, overworld.generator().getBiomeSource() instanceof DominionBiomeSource,
                "dominion:supercontinent's overworld biome source is " + overworld.generator().getBiomeSource());
        DominionBiomeSource source = (DominionBiomeSource) overworld.generator().getBiomeSource();
        List<String> missing = new ArrayList<>();
        for (String id : ContinentPlan.possibleBiomes(source.config())) if (!source.contains(id)) missing.add(id);
        DominionGameTests.check(helper, missing.isEmpty(), "the Dominion world type turns these biomes into plains: " + missing);
        // Each plan biome comes back as itself, not plains.
        for (String id : List.of("minecraft:ocean", "minecraft:deep_cold_ocean", "minecraft:river", "minecraft:taiga")) {
            String got = source.holder(id).unwrapKey().map(k -> k.identifier().toString()).orElse("?");
            DominionGameTests.check(helper, got.equals(id), id + " generates as " + got);
        }
        helper.succeed();
    }

    /**
     * The same, made to happen every time: a biome source read while the biome registry holds only plains (as when
     * the game reads the world preset before it has finished loading biomes) still knows every biome once loading
     * is done. The check above only catches the problem on runs where the race goes the wrong way.
     */
    static void biomesReadAfterLoading(GameTestHelper helper) {
        HolderLookup.RegistryLookup<Biome> real = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        boolean[] loading = {true};
        HolderLookup.RegistryLookup<Biome> stillLoading = new HolderLookup.RegistryLookup.Delegate<>() {
            @Override
            public HolderLookup.RegistryLookup<Biome> parent() {
                return real;
            }

            @Override
            public Optional<Holder.Reference<Biome>> get(ResourceKey<Biome> id) {
                return loading[0] && !id.equals(Biomes.PLAINS) ? Optional.empty() : real.get(id);
            }
        };
        DominionBiomeSource source = new DominionBiomeSource(stillLoading, DominionBiomeSource.Settings.empty());
        loading[0] = false;
        List<String> missing = new ArrayList<>();
        for (String id : ContinentPlan.possibleBiomes(source.config())) if (!source.contains(id)) missing.add(id);
        DominionGameTests.check(helper, missing.isEmpty(), "biomes not yet loaded when the world type was read stay plains: " + missing);
        helper.succeed();
    }
}
