package io.github.alexlacy.dominion.mobs.keepers;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Keepers pass through the world: every block they touch goes, except bedrock and other unbreakable blocks. The
 * Keeper of the Sea also stops at obsidian and anything as blast-proof (resistance 1200 or more).
 */
public final class KeeperBlocks {
    private KeeperBlocks() {}

    /** Most blocks cleared in one tick, so a keeper ploughing through a mountain can't stall the server. */
    private static final int MAX_PER_TICK = 256;

    /** Blast resistance at which a keeper stops: obsidian's. */
    static final float PROOF = 1200.0f;

    /** Whether the Keeper of the Sea may break this block: as breakable, but never obsidian or anything as blast-proof. */
    public static boolean seaBreakable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.getBlock().getExplosionResistance() >= PROOF) return false;
        return breakable(level, pos, state);
    }

    /** Whether a keeper may break this block: anything a player could break in survival. */
    public static boolean breakable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.liquid()) return false;
        // Bedrock, barriers, end portal frames, command blocks, reinforced deepslate: all have a destroy speed below 0.
        return state.getDestroySpeed(level, pos) >= 0;
    }

    /**
     * Clears the blocks in the entity's box (grown by grow), dropping nothing. A waterlogged block leaves its
     * water. One crunch per tick at most, no particles. Returns how many went.
     */
    public static int clear(ServerLevel level, Entity keeper, double grow) {
        return finish(level, keeper, clear(level, keeper.getBoundingBox().inflate(grow), MAX_PER_TICK, keeper instanceof KeeperOfTheSea));
    }

    /** Clears the blocks in every box (its body, then each part), MAX_PER_TICK in all. Returns how many went. */
    public static int clearAll(ServerLevel level, Entity keeper, Iterable<AABB> boxes) {
        int broken = 0;
        for (AABB box : boxes) {
            broken += clear(level, box, MAX_PER_TICK - broken, keeper instanceof KeeperOfTheSea);
            if (broken >= MAX_PER_TICK) break;
        }
        return finish(level, keeper, broken);
    }

    private static int clear(ServerLevel level, AABB box, int cap, boolean sea) {
        if (cap <= 0) return 0;
        int minY = Math.max(level.getMinY(), (int) Math.floor(box.minY));
        int maxY = Math.min(level.getMaxY(), (int) Math.floor(box.maxY));
        int broken = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = (int) Math.floor(box.minX); x <= (int) Math.floor(box.maxX); x++) {
            for (int z = (int) Math.floor(box.minZ); z <= (int) Math.floor(box.maxZ); z++) {
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);
                    if (!level.isLoaded(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (!(sea ? seaBreakable(level, pos, state) : breakable(level, pos, state))) continue;
                    level.removeBlock(pos, false);
                    if (++broken >= cap) return broken;
                }
            }
        }
        return broken;
    }

    private static int finish(ServerLevel level, Entity keeper, int broken) {
        if (broken > 0 && keeper.tickCount % 4 == 0) {
            level.playSound(null, keeper.getX(), keeper.getY(), keeper.getZ(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 0.6f, 0.5f);
        }
        return broken;
    }
}
