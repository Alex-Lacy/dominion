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

    /** Your own Founding Altar shows the offering; a second click, holding the goods, gives it. Outpost altars and other people's do nothing. */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
                                                                  net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (!state.is(ClaimEvents.FOUNDING_ALTAR.get())) return net.minecraft.world.InteractionResult.PASS;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer sp)) return net.minecraft.world.InteractionResult.SUCCESS;
        if (Claims.session() == null || !player.getUUID().equals(Claims.owner(Claims.cellAt(pos)))) return net.minecraft.world.InteractionResult.PASS;
        String text = Claims.offering(sp, true);
        if (text == null) return net.minecraft.world.InteractionResult.PASS;
        sp.sendSystemMessage(net.minecraft.network.chat.Component.literal(text).withStyle(net.minecraft.ChatFormatting.GOLD));
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
