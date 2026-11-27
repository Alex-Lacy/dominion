package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the Dominion world type's pieces and switches the continent plan on for Dominion worlds. */
public final class DominionWorldgen {
    public static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, Dominion.MODID);
    public static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_FUNCTIONS =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, Dominion.MODID);

    static {
        BIOME_SOURCES.register("planned", () -> DominionBiomeSource.CODEC);
        DENSITY_FUNCTIONS.register("planned_continents", () -> PlannedContinents.CODEC);
    }

    private DominionWorldgen() {}

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BIOME_SOURCES.register(modBus);
        DENSITY_FUNCTIONS.register(modBus);
        VeinStructures.register(modBus);
        gameBus.addListener(DominionWorldgen::onLevelLoad);
        gameBus.addListener((ServerStoppedEvent e) -> ActivePlan.clear());
    }

    private static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        if (level.getChunkSource().getGenerator().getBiomeSource() instanceof DominionBiomeSource) {
            ContinentPlan plan = ActivePlan.activate(level.getSeed());
            Dominion.LOGGER.info("Dominion world: continent plan for seed {} ({} regions, {} attempts)",
                    level.getSeed(), plan.regions().size(), plan.attempts());
        } else {
            ActivePlan.clear();
        }
    }
}
