package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The heart of a territory: placed by the Founding Stone. Explosions can't break it; mining it gives the stone
 * back, and the stone can then set it down again anywhere in the same player's land.
 */
public class FoundingAltarBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.box(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 12 / 16.0, 14 / 16.0);

    public FoundingAltarBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    /** Only a pickaxe lifts an altar (by hand it would break and lose the stone). */
    @Override
    protected float getDestroyProgress(BlockState state, net.minecraft.world.entity.player.Player player, BlockGetter level, BlockPos pos) {
        if (!player.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
