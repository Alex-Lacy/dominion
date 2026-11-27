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
 * Server-side view of the claim map. In a Dominion world it is bound to the claims saved with the world
 * (see claims.Claims); otherwise (game tests, other worlds) it is an in-memory map with the configured cell size.
 * Allies and the wilderness rules come later.
 */
public final class Territory {
    private static final ClaimMap UNBOUND = new ClaimMap();
    private static volatile ClaimMap claims = UNBOUND;
    private static volatile CellGrid boundGrid;

    private Territory() {}

    public static ClaimMap claims() {
        return claims;
    }

    public static void bind(ClaimMap map, CellGrid grid) {
        claims = map;
        boundGrid = grid;
    }

    public static void unbind() {
        claims = UNBOUND;
        boundGrid = null;
    }

    public static CellGrid grid() {
        CellGrid g = boundGrid;
        return g != null ? g : new CellGrid(DominionConfig.CELL_CHUNKS.getAsInt());
    }

    public static CellPos cellAt(BlockPos pos) {
        return grid().cellOfBlock(pos.getX(), pos.getZ());
    }

    public static Optional<UUID> ownerAt(BlockPos pos) {
        return claims.owner(cellAt(pos));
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
