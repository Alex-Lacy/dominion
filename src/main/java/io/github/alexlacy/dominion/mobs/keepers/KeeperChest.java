package io.github.alexlacy.dominion.mobs.keepers;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * The Keeper of the Sea's drops go into a chest rather than into the sea: at sea level above where it died
 * (waterlogged), or the first open space above it on land, and a double chest if one won't hold them.
 *
 * <p>The chest is set by the world, not placed by a player, so the wilderness rules leave it alone: it doesn't
 * vanish like player-placed blocks, and the no-containers rule (which only stops players placing them) doesn't
 * apply.
 */
public final class KeeperChest {
    private KeeperChest() {}

    static final int SINGLE = 27;
    /** Where the last death chest went (for the game tests). */
    public static @org.jspecify.annotations.Nullable BlockPos lastChest;
    /** How far up it looks for room on land. */
    private static final int SEARCH_UP = 24;

    public static void register(IEventBus gameBus) {
        gameBus.addListener(KeeperChest::onDrops);
    }

    private static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof KeeperOfTheSea keeper) || !(keeper.level() instanceof ServerLevel level)) return;
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemEntity item : event.getDrops()) stacks.add(item.getItem().copy());
        if (stacks.isEmpty()) return;
        event.setCanceled(true);
        lastChest = place(level, keeper.blockPosition(), stacks);
    }

    /** Puts the stacks in a chest over pos; anything that won't fit drops beside it. Returns where it went. */
    public static BlockPos place(ServerLevel level, BlockPos died, List<ItemStack> drops) {
        List<ItemStack> stacks = merge(drops);
        boolean dbl = stacks.size() > SINGLE;
        BlockPos at = spot(level, died, dbl);
        BlockState left = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
                .setValue(ChestBlock.TYPE, dbl ? ChestType.LEFT : ChestType.SINGLE);
        BlockPos other = partner(at);
        set(level, at, left);
        if (dbl) set(level, other, left.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        int i = 0;
        i = fill(level, at, stacks, i);
        if (dbl) i = fill(level, other, stacks, i);
        for (; i < stacks.size(); i++) {
            ItemEntity spill = new ItemEntity(level, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, stacks.get(i));
            spill.setExtendedLifetime();
            level.addFreshEntity(spill);
        }
        level.playSound(null, at, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 1.5f, 0.6f);
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 30, 0.6, 0.6, 0.6, 0.1);
        return at;
    }

    /** Sea level (the top water block) above it at sea, else the first open space at or above where it died. */
    static BlockPos spot(ServerLevel level, BlockPos died, boolean dbl) {
        int surface = level.getSeaLevel() - 1;
        BlockPos sea = new BlockPos(died.getX(), Math.max(surface, died.getY()), died.getZ());
        if (died.getY() <= surface && fits(level, sea, dbl)) return sea;
        BlockPos.MutableBlockPos p = died.mutable();
        for (int up = 0; up < SEARCH_UP; up++) {
            p.setY(Math.min(died.getY() + up, level.getMaxY() - 1));
            if (fits(level, p, dbl)) return p.immutable();
        }
        return sea;
    }

    private static boolean fits(ServerLevel level, BlockPos p, boolean dbl) {
        return open(level, p) && (!dbl || open(level, partner(p)));
    }

    /** Where the right half of a double chest goes: its left half faces north, so east of it. */
    static BlockPos partner(BlockPos p) {
        return p.relative(ChestBlock.getConnectedDirection(Blocks.CHEST.defaultBlockState()
                .setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.LEFT)));
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        if (!level.isInWorldBounds(p) || level.getBlockEntity(p) != null) return false;
        BlockState s = level.getBlockState(p);
        // Sea ice too: it's often fought in ice, and the chest should still sit at the surface.
        return s.isAir() || s.canBeReplaced() || s.is(Blocks.WATER) || s.is(BlockTags.ICE);
    }

    private static void set(ServerLevel level, BlockPos p, BlockState chest) {
        boolean wet = level.getFluidState(p).getType() == Fluids.WATER;
        level.setBlock(p, chest.setValue(ChestBlock.WATERLOGGED, wet), 3);
    }

    private static int fill(ServerLevel level, BlockPos p, List<ItemStack> stacks, int from) {
        if (!(level.getBlockEntity(p) instanceof ChestBlockEntity chest)) return from;
        int slot = 0;
        while (from < stacks.size() && slot < chest.getContainerSize()) chest.setItem(slot++, stacks.get(from++));
        chest.setChanged();
        return from;
    }

    /** Folds like stacks together, so 8 rolls of bone blocks take 4 slots rather than 8. */
    static List<ItemStack> merge(List<ItemStack> drops) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack d : drops) {
            ItemStack left = d.copy();
            for (ItemStack o : out) {
                if (left.isEmpty()) break;
                if (!ItemStack.isSameItemSameComponents(o, left)) continue;
                int move = Math.min(left.getCount(), o.getMaxStackSize() - o.getCount());
                if (move <= 0) continue;
                o.grow(move);
                left.shrink(move);
            }
            while (!left.isEmpty()) out.add(left.split(left.getMaxStackSize()));
        }
        return out;
    }
}
