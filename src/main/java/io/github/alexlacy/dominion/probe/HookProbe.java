package io.github.alexlacy.dominion.probe;

import java.util.List;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraft.world.level.material.FlowingFluid;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.StructureModifier;

/**
 * Compile-time check that the 26.3 types the plan depends on still exist under these names.
 * If Mojang or NeoForge moves one, the CI build fails here first, pointing at the import.
 */
public final class HookProbe {
    public static final List<Class<?>> TARGETS = List.of(
            // Worldgen (milestone 1)
            BiomeSource.class,
            DensityFunction.class,
            NoiseBasedChunkGenerator.class,
            NoiseGeneratorSettings.class,
            Structure.class,
            StructureType.class,
            StructurePlacement.class,
            StructurePlacementType.class,
            BiomeModifier.class,
            StructureModifier.class,
            IGlobalLootModifier.class,
            // Code-patch targets (milestone 4)
            FlowingFluid.class,
            FireBlock.class,
            HopperBlockEntity.class,
            Raid.class,
            TreeGrower.class);

    private HookProbe() {}
}
