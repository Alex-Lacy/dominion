package dominion.mobs.keepers;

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
 * (waterlogged), or the first open space above that, and a double chest if one won't hold them.
 *
 * <p>The chest is set by the world, not placed by a player, so it doesn't decay like player-placed blocks and the
 * no-containers rule doesn't apply. It's only for carrying the loot off, not for keeping things in: it disappears
 * once it's emptied, and anyone may break it open in the wilderness (it drops what's in it, never the chest). In a
 * claim the claim's rules apply as to any chest. No timer, so loot isn't lost while a fight goes on.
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
        gameBus.addListener(KeeperChest::onBlockDrops);
        gameBus.addListener((net.neoforged.neoforge.event.tick.LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel level && level.getGameTime() % 20 == 0) sweep(level);
        });
        gameBus.addListener((net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close e) -> {
            if (e.getEntity().level() instanceof ServerLevel level) sweep(level);
        });
    }

    /** Every loot chest of one level, saved with the world (data/dominion_keeper_chests.dat). */
    static final class Chests extends net.minecraft.world.level.saveddata.SavedData {
        static final com.mojang.serialization.Codec<Chests> CODEC = BlockPos.CODEC.listOf().xmap(Chests::new, c -> List.copyOf(c.at));
        static final net.minecraft.world.level.saveddata.SavedDataType<Chests> TYPE = new net.minecraft.world.level.saveddata.SavedDataType<>(
                net.minecraft.resources.Identifier.parse("dominion:keeper_chests"), Chests::new, CODEC);
        final java.util.Set<BlockPos> at = new java.util.HashSet<>();

        Chests() {}

        private Chests(List<BlockPos> list) {
            at.addAll(list);
        }

        static Chests of(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(TYPE);
        }

        void add(BlockPos p) {
            if (at.add(p.immutable())) setDirty();
        }

        void remove(BlockPos p) {
            if (at.remove(p)) setDirty();
        }
    }

    /** Whether the block at pos is (half of) a Keeper's loot chest. */
    public static boolean isLootChest(ServerLevel level, BlockPos pos) {
        Chests c = Chests.of(level);
        return !c.at.isEmpty() && c.at.contains(pos) && level.getBlockState(pos).is(Blocks.CHEST);
    }

    /** Broken open: what's in it drops (the chest does that itself), but not the chest. */
    private static void onBlockDrops(net.neoforged.neoforge.event.level.BlockDropsEvent event) {
        ServerLevel level = event.getLevel();
        Chests c = Chests.of(level);
        if (!c.at.contains(event.getPos())) return;
        event.getDrops().removeIf(item -> item.getItem().is(net.minecraft.world.item.Items.CHEST));
        c.remove(event.getPos());
    }

    /** Takes away loot chests that have been emptied (both halves of a double), and forgets ones that are gone. */
    public static void sweep(ServerLevel level) {
        Chests c = Chests.of(level);
        if (c.at.isEmpty()) return;
        for (BlockPos p : List.copyOf(c.at)) {
            if (!level.isLoaded(p)) continue;
            BlockState state = level.getBlockState(p);
            if (!state.is(Blocks.CHEST)) {
                c.remove(p);
                continue;
            }
            BlockPos other = state.getValue(ChestBlock.TYPE) == ChestType.SINGLE ? null : p.relative(ChestBlock.getConnectedDirection(state));
            if (!empty(level, p) || (other != null && level.getBlockState(other).is(Blocks.CHEST) && !empty(level, other))) continue;
            vanish(level, p);
            if (other != null && c.at.contains(other)) vanish(level, other);
        }
    }

    private static boolean empty(ServerLevel level, BlockPos p) {
        return level.getBlockEntity(p) instanceof ChestBlockEntity chest && chest.isEmpty();
    }

    private static void vanish(ServerLevel level, BlockPos p) {
        BlockState state = level.getBlockState(p);
        Chests.of(level).remove(p);
        if (!state.is(Blocks.CHEST)) return;
        boolean wet = state.getValue(ChestBlock.WATERLOGGED);
        level.setBlock(p, wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        level.sendParticles(ParticleTypes.BUBBLE_POP, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 20, 0.4, 0.4, 0.4, 0.05);
        level.playSound(null, p, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 1.0f, 0.8f);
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
        Chests.of(level).add(at);
        if (dbl) Chests.of(level).add(other);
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

    /**
     * Sea level (the top water block) in its column, wherever it died (in the deep, mid-breach, or chasing a flier);
     * if that block can't be replaced (a deck, say), the first open space above it; failing that, the first above
     * where it died.
     */
    static BlockPos spot(ServerLevel level, BlockPos died, boolean dbl) {
        int surface = level.getSeaLevel() - 1;
        BlockPos sea = new BlockPos(died.getX(), surface, died.getZ());
        for (BlockPos from : List.of(sea, died)) {
            BlockPos.MutableBlockPos p = from.mutable();
            for (int up = 0; up < SEARCH_UP; up++) {
                p.setY(Math.min(from.getY() + up, level.getMaxY() - 1));
                if (fits(level, p, dbl)) return p.immutable();
            }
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
