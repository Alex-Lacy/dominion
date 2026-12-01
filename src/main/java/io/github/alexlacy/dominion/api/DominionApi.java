package io.github.alexlacy.dominion.api;

import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.border.BorderRules;
import io.github.alexlacy.dominion.claims.Treaties;
import io.github.alexlacy.dominion.core.Treaty;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import org.jspecify.annotations.Nullable;

/**
 * Dominion's API for other mods (Dark Torch, Wrought): who owns land and what may happen there. This is the only
 * Dominion class other mods should call; everything else may change between releases.
 *
 * <p>Stability: within one {@link #VERSION}, these methods keep their names, parameters and meaning. New methods
 * can be added. Changing or removing one bumps VERSION, and DominionApiTest pins the list so it can't happen by
 * accident. Other mods find this class by name when Dominion is installed (so they need nothing from Dominion to
 * build), check VERSION, and fall back to "no claims" behaviour when it's missing or newer than they know.
 *
 * <p>Everything here is server side and cheap enough to call per block.
 */
public final class DominionApi {
    private DominionApi() {}

    /** The API version. 1: rulesApply, ownerAt, isClaimed, mayBreak, mayAffect, allied. */
    public static final int VERSION = 1;

    /** Whether claim rules apply in this level at all (the overworld of a world with protection on). */
    public static boolean rulesApply(LevelAccessor level) {
        return Territory.rulesApply(level);
    }

    /** The player who owns the land at pos, or empty for unclaimed land or a level where claims don't apply. */
    public static Optional<UUID> ownerAt(LevelAccessor level, BlockPos pos) {
        return Territory.rulesApply(level) ? Territory.ownerAt(pos) : Optional.empty();
    }

    /** Whether the land at pos is someone's claim. */
    public static boolean isClaimed(LevelAccessor level, BlockPos pos) {
        return ownerAt(level, pos).isPresent();
    }

    /**
     * May something acting for this player (a boss they summoned, a machine they own, a tool's area effect) break the
     * block at pos? Their own land, and land whose owner has granted them an Alliance treaty; never the wilderness or
     * anyone else's land, and never a founding altar that isn't theirs. The player may be offline. Always true where
     * claim rules don't apply.
     */
    public static boolean mayBreak(LevelAccessor level, BlockPos pos, @Nullable UUID player) {
        return Territory.mayBreakFor(level, pos, player);
    }

    /**
     * May whatever is at {@code from} affect {@code to}: fire or darkness spreading, a block growing or flowing across?
     * Yes within one owner's land or into the wilderness, no across into someone else's claim.
     */
    public static boolean mayAffect(LevelReader level, BlockPos from, BlockPos to) {
        return BorderRules.mayAffect(level, from, to);
    }

    /** Has {@code owner} granted {@code other} an Alliance treaty (or are they the same player)? */
    public static boolean allied(UUID owner, UUID other) {
        return owner.equals(other) || Treaties.tier(owner, other).atLeast(Treaty.Tier.ALLIANCE);
    }
}
