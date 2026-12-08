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

    public static final DeferredRegister<MapCodec<? extends net.minecraft.world.level.levelgen.feature.Feature>> FEATURE_TYPES =
            DeferredRegister.create(Registries.FEATURE_TYPE, Dominion.MODID);

    static {
        // Wild homes: crop patches, melons and cocoa where the scarcity data homes them (see WildPatchFeature).
        FEATURE_TYPES.register("wild_patch", () -> WildPatchFeature.CODEC);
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
        FEATURE_TYPES.register(modBus);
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
