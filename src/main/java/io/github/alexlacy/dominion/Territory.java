package io.github.alexlacy.dominion;

import io.github.alexlacy.dominion.core.CellGrid;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Server-side view of the claim map. Milestone 2 replaces the in-memory map with SavedData,
 * adds allies and the wilderness rules.
 */
public final class Territory {
    private static final ClaimMap CLAIMS = new ClaimMap();

    private Territory() {}

    public static ClaimMap claims() {
        return CLAIMS;
    }

    public static CellGrid grid() {
        return new CellGrid(DominionConfig.CELL_CHUNKS.getAsInt());
    }

    public static CellPos cellAt(BlockPos pos) {
        return grid().cellOfBlock(pos.getX(), pos.getZ());
    }

    public static Optional<UUID> ownerAt(BlockPos pos) {
        return CLAIMS.owner(cellAt(pos));
    }

    /** True if the actor may change the block at pos. Unclaimed land is allowed here; wilderness decay comes in milestone 2. */
    public static boolean canBuild(BlockPos pos, @Nullable Entity actor) {
        if (!DominionConfig.ENFORCE_PROTECTION.getAsBoolean()) {
            return true;
        }
        Optional<UUID> owner = ownerAt(pos);
        if (owner.isEmpty()) {
            return true;
        }
        return actor != null && owner.get().equals(actor.getUUID());
    }

    /** Explosions break nothing outside the territory of whoever caused them. */
    public static boolean explosionMayBreak(BlockPos pos, @Nullable Entity cause) {
        if (!DominionConfig.ENFORCE_PROTECTION.getAsBoolean()) {
            return true;
        }
        Optional<UUID> owner = ownerAt(pos);
        return owner.isPresent() && cause != null && owner.get().equals(cause.getUUID());
    }

    public static boolean isClaimed(BlockPos pos) {
        return ownerAt(pos).isPresent();
    }

    public static boolean sameOwner(BlockPos a, BlockPos b) {
        return ownerAt(a).equals(ownerAt(b));
    }
}
