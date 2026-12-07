package io.github.alexlacy.dominion.claims;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;

/** Unstuck Blocks in hand (see {@link Unstuck}): they don't fit in bundles or shulker boxes. */
public class UnstuckItem extends BlockItem {
    public UnstuckItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }
}
