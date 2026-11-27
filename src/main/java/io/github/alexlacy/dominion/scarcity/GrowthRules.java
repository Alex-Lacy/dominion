package io.github.alexlacy.dominion.scarcity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reads each block's and animal's home from the scarcity preset (milestone 3).
 * Placeholder: everything may grow and breed.
 */
public final class GrowthRules {
    private GrowthRules() {}

    public static boolean mayGrow(LevelAccessor level, BlockPos pos, BlockState state) {
        return true;
    }

    public static boolean mayGrowFeature(LevelAccessor level, BlockPos pos) {
        return true;
    }

    public static boolean mayBreed(LevelAccessor level, BlockPos pos, EntityType<?> type) {
        return true;
    }

    /** Babies that hatch from eggs or spawn rather than from Animal breeding: turtles, tadpoles, sniffers. */
    public static boolean isEggHatchling(Entity entity) {
        return false;
    }
}
