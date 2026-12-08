package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jspecify.annotations.Nullable;

/**
 * An Unstuck Block (see {@link Unstuck}): a temporary block to climb out of a pit with. It crumbles to nothing a
 * few minutes after it's placed, whole for its first quarter, then cracking (age 1 to 3), and drops nothing.
 */
public class UnstuckBlock extends Block implements EntityBlock {
    public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 3);

    public UnstuckBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new UnstuckBlockEntity(pos, state);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (ctx.getPlayer() == null) return null; // dispensers and the like can't place it
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            String why = Unstuck.whyNot(sp, ctx.getLevel(), ctx.getClickedPos(), ctx.getItemInHand());
            if (why != null) {
                Unstuck.refuse(sp, why);
                return null;
            }
        }
        return defaultBlockState();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof UnstuckBlockEntity be) {
            be.placed(placer == null ? null : placer.getUUID(), sl.getGameTime());
            sl.scheduleTick(pos, this, Unstuck.nextTick(0, Unstuck.lifetimeTicks()));
        }
    }

    /** Crumbles when its time is up; before that, cracks in stages after its first quarter. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        long placedAt = level.getBlockEntity(pos) instanceof UnstuckBlockEntity be ? be.placedAt() : level.getGameTime() - Unstuck.lifetimeTicks();
        long age = level.getGameTime() - placedAt;
        int life = Unstuck.lifetimeTicks();
        if (age >= life) {
            crumble(level, pos, state);
            return;
        }
        int stage = Unstuck.crackStage(age, life);
        if (stage != state.getValue(AGE)) level.setBlock(pos, state.setValue(AGE, stage), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, Unstuck.nextTick(age, life));
    }

    /** Gone: no drops, a puff of dust and a sound. */
    static void crumble(ServerLevel level, BlockPos pos, BlockState state) {
        level.removeBlock(pos, false);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.05);
        // A puff of dust over the shards, so it reads as crumbling away and not as someone breaking it.
        level.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.8f, 0.8f);
    }

    /**
     * Only the placer and the land's owner (or their allies) can break it; for everyone else it's unbreakable.
     * Only the server knows who placed it (the block entity isn't sent to clients), so the client always mines it
     * normally and the server decides: a refused break is put back, with a message saying why.
     */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (player instanceof ServerPlayer && !Unstuck.mayBreak(level, pos, player)) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }
}
