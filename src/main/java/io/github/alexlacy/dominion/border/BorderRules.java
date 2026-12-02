package io.github.alexlacy.dominion.border;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.Territory;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import org.jspecify.annotations.Nullable;

/**
 * One rule for everything that crosses a border on its own: water and lava, fire, pistons, hoppers,
 * dispensers, portal exits and raids. An effect that starts at {@code from} may change {@code to} unless
 * {@code to} is claimed by someone who doesn't also own {@code from}. So nothing reaches into a claim from
 * the wilderness or from a neighbour's land, while owners can do what they like inside their own, and
 * things leaving a claim into the wilderness are the wilderness rules' business.
 *
 * The code patches in the mixin package only call into this class, so the rules live in one place.
 * dominion.mixins.json sets defaultRequire 1: if a Minecraft update renames or removes a patch target,
 * the game (and the CI smoke run) fails at start instead of the patch silently doing nothing, and
 * BorderSmoke tests what each patch does.
 */
public final class BorderRules {
    private BorderRules() {}

    /** The fire block currently ticking (set by the fire patch around FireBlock.tick). */
    public static final ThreadLocal<BlockPos> FIRE_SOURCE = new ThreadLocal<>();
    /** The entity going through a Nether portal (set by the portal patch around getPortalDestination). */
    public static final ThreadLocal<Entity> TRAVELLER = new ThreadLocal<>();

    /** Do claim rules apply in this level? The overworld only; the Nether and the End are open. */
    public static boolean applies(@Nullable LevelReader level) {
        return DominionConfig.ENFORCE_PROTECTION.getAsBoolean()
                && level instanceof Level l && l.dimension() == Level.OVERWORLD;
    }

    /** May an effect that starts at from change the block at to? */
    public static boolean mayAffect(@Nullable LevelReader level, BlockPos from, BlockPos to) {
        if (!applies(level)) return true;
        Optional<UUID> target = Territory.ownerAt(to);
        return target.isEmpty() || target.equals(Territory.ownerAt(from));
    }

    /** Fire: may the fire block now ticking burn or ignite pos? */
    public static boolean fireMay(@Nullable LevelReader level, BlockPos pos) {
        BlockPos source = FIRE_SOURCE.get();
        return source == null || mayAffect(level, source, pos);
    }

    /**
     * Fire: may the fire now ticking burn the block at pos away? Not across a border, and not a natural block in
     * the wilderness (no one may break those, so no one may burn them either). Blocks players placed there burn.
     */
    public static boolean fireMayBurn(@Nullable LevelReader level, BlockPos pos) {
        return fireMay(level, pos) && !naturalWild(level, pos);
    }

    /**
     * Fire: may it light the empty space at pos? Not across a border, and in the wilderness only beside a block
     * a player placed, so a lit forest doesn't fill with flames that can burn nothing.
     */
    public static boolean fireMayIgnite(@Nullable LevelReader level, BlockPos pos) {
        if (!fireMay(level, pos)) return false;
        if (!(level instanceof net.minecraft.server.level.ServerLevel sl) || !Territory.wildernessRules(sl) || Territory.isClaimed(pos)) return true;
        var wild = io.github.alexlacy.dominion.claims.Wilderness.of(sl);
        for (var d : net.minecraft.core.Direction.values()) {
            if (wild.isPlaced(pos.relative(d))) return true;
        }
        return false;
    }

    /** A natural block (not placed by a player) in the wilderness, where wilderness rules apply. */
    public static boolean naturalWild(@Nullable LevelReader level, BlockPos pos) {
        return level instanceof net.minecraft.server.level.ServerLevel sl && Territory.wildernessRules(sl) && !Territory.isClaimed(pos)
                && !io.github.alexlacy.dominion.claims.Wilderness.of(sl).isPlaced(pos);
    }

    /**
     * A bucket is about to empty at pos. In the wilderness it may not wash away a natural plant or other
     * replaceable block (that would be breaking it). Returns false to refuse.
     */
    public static boolean bucketMayEmpty(LevelReader level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.isAir() || state.liquid()) return true;
        return !state.canBeReplaced() || !naturalWild(level, pos);
    }

    /**
     * A bucket emptied at pos. A source it poured into the wilderness is noted like a placed block, so it
     * dries up on the same timer. wasLiquid: pos held a fluid block before (a lake's own water stays).
     */
    public static void bucketEmptied(net.minecraft.world.entity.@Nullable LivingEntity user, net.minecraft.world.level.Level level, BlockPos pos, boolean wasLiquid) {
        if (wasLiquid || !(level instanceof net.minecraft.server.level.ServerLevel sl) || !Territory.wildernessRules(sl) || Territory.isClaimed(pos)) return;
        if (user instanceof net.minecraft.world.entity.player.Player p && p.isCreative()) return;
        if (!(sl.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) return; // waterlogged blocks keep their water
        io.github.alexlacy.dominion.claims.Wilderness.of(sl).placed(pos, sl.getGameTime());
    }

    /** May a Nether portal exit be built at pos? Only in the wilderness or in the traveller's own land. */
    public static boolean portalMayOpen(@Nullable LevelReader level, BlockPos pos) {
        if (!applies(level)) return true;
        Optional<UUID> owner = Territory.ownerAt(pos);
        if (owner.isEmpty()) return true;
        Entity traveller = TRAVELLER.get();
        return traveller != null && owner.get().equals(traveller.getUUID());
    }

    /** Tell the traveller why the portal didn't take them anywhere. */
    public static void portalRefused() {
        if (TRAVELLER.get() instanceof ServerPlayer p) {
            p.sendOverlayMessage(Component.literal("This portal would open in someone else's land. Build one somewhere else.").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }

    /** How far a raid looks for village beds, bells and workstations around the player (vanilla's raid reach). */
    static final int RAID_VILLAGE_REACH = 64;

    /** A raid may start only in the wilderness or in the land of the player who brought the omen. */
    public static boolean raidMayStart(ServerPlayer player, BlockPos pos) {
        if (!applies(player.level())) return true;
        Optional<UUID> owner = Territory.ownerAt(pos);
        boolean ok = owner.isEmpty() || owner.get().equals(player.getUUID());
        // The raid gathers on the village it finds, which can lie across a border from where the player stands.
        if (ok && player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            ok = sl.getPoiManager().getInRange(h -> h.is(net.minecraft.tags.PoiTypeTags.VILLAGE), pos, RAID_VILLAGE_REACH,
                            net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY)
                    .map(r -> Territory.ownerAt(r.getPos()))
                    .allMatch(o -> o.isEmpty() || o.get().equals(player.getUUID()));
        }
        if (!ok) player.sendOverlayMessage(Component.literal("A raid can't start in or beside someone else's land.").withStyle(net.minecraft.ChatFormatting.RED));
        return ok;
    }

    /** Run something with a known portal traveller (tests use this; the portal patch sets it in play). */
    public static <T> T withTraveller(@Nullable Entity traveller, java.util.function.Supplier<T> body) {
        Entity before = TRAVELLER.get();
        TRAVELLER.set(traveller);
        try {
            return body.get();
        } finally {
            if (before == null) TRAVELLER.remove(); else TRAVELLER.set(before);
        }
    }
}
