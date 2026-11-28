package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** The claim table: right-click for a map of the cells around it, their owners and prices, and pay for land there. */
public class ClaimTableBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public ClaimTableBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) {
            // Sneak to open the deed tray instead of the map.
            if (sp.isShiftKeyDown()) ClaimTable.openTray(sp, pos);
            else ClaimTable.open(sp, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ClaimTableBlockEntity(pos, state);
    }
}
