package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the Dominion world type's pieces and switches the continent plan on for Dominion worlds. */
public final class DominionWorldgen {
    public static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, Dominion.MODID);
    public static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_FUNCTIONS =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, Dominion.MODID);

    public static final DeferredRegister<MapCodec<? extends BiomeModifier>> BIOME_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, Dominion.MODID);

    public static final DeferredRegister<net.minecraft.world.level.levelgen.feature.Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, Dominion.MODID);

    static {
        // Wild homes: crop patches, melons and cocoa where the scarcity data homes them (see WildPatchFeature).
        FEATURES.register("wild_carrot", () -> new WildPatchFeature(WildPatchFeature.Kind.CROP, "minecraft:carrot",
                net.minecraft.world.level.block.Blocks.CARROTS, java.util.Set.of()));
        FEATURES.register("wild_potato", () -> new WildPatchFeature(WildPatchFeature.Kind.CROP, "minecraft:potato",
                net.minecraft.world.level.block.Blocks.POTATOES, java.util.Set.of()));
        FEATURES.register("wild_beetroot", () -> new WildPatchFeature(WildPatchFeature.Kind.CROP, "minecraft:beetroot",
                net.minecraft.world.level.block.Blocks.BEETROOTS, java.util.Set.of()));
        // Vanilla taiga biomes already have berry bushes; the patches fill the other boreal homes.
        FEATURES.register("wild_sweet_berries", () -> new WildPatchFeature(WildPatchFeature.Kind.BUSH, "minecraft:sweet_berries",
                net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH, WildPatchFeature.VANILLA_BERRIES));
        FEATURES.register("wild_melon", () -> new WildPatchFeature(WildPatchFeature.Kind.BLOCK, "minecraft:melon",
                net.minecraft.world.level.block.Blocks.MELON, WildPatchFeature.VANILLA_MELONS));
        FEATURES.register("wild_cocoa", () -> new WildPatchFeature(WildPatchFeature.Kind.COCOA, "minecraft:cocoa_beans",
                net.minecraft.world.level.block.Blocks.COCOA, WildPatchFeature.VANILLA_COCOA));
        BIOME_MODIFIERS.register("in_dominion_worlds", () -> OnlyInDominionWorlds.CODEC);
        BIOME_SOURCES.register("planned", () -> DominionBiomeSource.CODEC);
        DENSITY_FUNCTIONS.register("planned_continents", () -> PlannedContinents.CODEC);
        DENSITY_FUNCTIONS.register("planned_erosion", () -> PlannedErosion.CODEC);
    }

    private DominionWorldgen() {}

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BIOME_SOURCES.register(modBus);
        DENSITY_FUNCTIONS.register(modBus);
        BIOME_MODIFIERS.register(modBus);
        FEATURES.register(modBus);
        VeinStructures.register(modBus);
        gameBus.addListener(DominionWorldgen::onLevelLoad);
        gameBus.addListener((ServerStoppedEvent e) -> {
            ActivePlan.clear();
            StrongholdSites.clear();
        });
        gameBus.addListener(DominionCommands::register);
        Pregen.register(gameBus);
    }

    private static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        if (level.getChunkSource().getGenerator().getBiomeSource() instanceof DominionBiomeSource source) {
            ContinentPlan plan = ActivePlan.activate(level.getSeed(), source.config());
            Dominion.LOGGER.info("Dominion world for {} players: seed {}, {} regions of {} blocks, continent {} blocks across, {} attempts",
                    source.players(), level.getSeed(), plan.regions().size(), source.config().regionSizeBlocks(),
                    Math.round(2 * plan.continentRadius()), plan.attempts());
            if (!plan.problems().isEmpty()) {
                Dominion.LOGGER.warn("Dominion plan problems: {}", plan.problems());
            }
            PlanMap.writeInBackground(plan, level.getServer().getWorldPath(LevelResource.ROOT).resolve("dominion-map.png"));
        } else {
            ActivePlan.clear();
        }
    }
}
