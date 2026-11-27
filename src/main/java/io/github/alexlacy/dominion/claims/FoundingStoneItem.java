package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import org.jspecify.annotations.Nullable;

/**
 * Use on the ground to found your territory: the cell you clicked and the 8 around it become yours, and the
 * Founding Altar is set down there as its heart. Mining the altar gives the stone back; with land of your own,
 * the stone sets the altar down again anywhere in it. Used outside your land it founds an outpost, a second
 * start far from home, for the price of about nine claims (shown first, paid on a second use).
 */
public final class FoundingStoneItem extends Item {
    public FoundingStoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos clicked = context.getClickedPos();
        boolean founded = Claims.session() != null && !Claims.session().state().map().cellsOf(player.getUUID()).isEmpty();
        if (founded && !player.getUUID().equals(Claims.owner(Claims.cellAt(clicked)))) {
            // Outside your land: an outpost. The first use shows the price, a second use on the same cell pays.
            String msg = outpost(player, clicked);
            player.sendSystemMessage(Component.literal(msg));
            return InteractionResult.SUCCESS_SERVER;
        }
        String problem = founded ? moveAltar(player, clicked, context.getClickedFace()) : found(player, clicked, context.getClickedFace());
        if (problem != null) {
            player.sendSystemMessage(Component.literal(problem));
            return InteractionResult.FAIL;
        }
        if (!player.isCreative()) context.getItemInHand().shrink(1);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** First use: found the territory, set down the altar, hand out settler's supplies. Null on success. */
    static @Nullable String found(ServerPlayer player, BlockPos clicked, Direction face) {
        String problem = Claims.found(player, clicked);
        if (problem != null) return problem;
        BlockPos at = altarSpot(player, clicked, face);
        if (at != null) player.level().setBlockAndUpdate(at, ClaimEvents.FOUNDING_ALTAR.get().defaultBlockState());
        int side = Claims.session().layout().cellBlocks();
        player.sendSystemMessage(Component.literal("Territory founded: 9 cells of " + side + " x " + side
                + " blocks around here are yours, and the Founding Altar marks its heart. Use /claim to see what the next cell costs."));
        var loc = io.github.alexlacy.dominion.scarcity.GrowthRules.locator(player.level());
        if (loc != null && io.github.alexlacy.dominion.DominionConfig.SETTLER_SUPPLIES.getAsBoolean()) {
            var kit = SettlerKit.forPlace(loc, clicked.getX(), clicked.getZ());
            SettlerKit.give(player, kit);
            player.sendSystemMessage(Component.literal("Settler's supplies: " + SettlerKit.describe(kit) + "."));
        }
        return null;
    }

    private static final java.util.Map<java.util.UUID, Object[]> PENDING = new java.util.HashMap<>();
    /** How long a shown outpost price waits for the second use, in ticks. */
    static final int CONFIRM_TICKS = 20 * 20;

    /**
     * Founding an outpost, a second start far from home: the first use on a cell shows its price, a second use
     * on the same cell within 20 seconds pays it from the pack and claims the 3x3 there. Returns what to say.
     */
    public static String outpost(ServerPlayer player, BlockPos clicked) {
        var cell = Claims.cellAt(clicked);
        long now = player.level().getGameTime();
        Object[] last = PENDING.get(player.getUUID());
        boolean confirm = last != null && last[0].equals(cell) && now - (long) last[1] <= CONFIRM_TICKS;
        if (!confirm) {
            String problem = Claims.outpostProblem(player, clicked);
            if (problem != null) return problem;
            var q = Claims.outpostQuote(player, cell);
            PENDING.put(player.getUUID(), new Object[] {cell, now});
            var missing = Claims.missing(player.getInventory(), q);
            return "An outpost here (the 9 cells around this one) costs " + String.format("%.1f", q.vp()) + " VP: " + ClaimCommands.items(q) + "."
                    + (missing.isEmpty() ? " Use the stone here again within 20 seconds to pay and found it." : " Still needed: " + String.join(", ", missing) + ".");
        }
        PENDING.remove(player.getUUID());
        String problem = Claims.foundOutpost(player, clicked);
        if (problem != null) return problem;
        int side = Claims.session().layout().cellBlocks();
        return "Outpost founded: 9 cells of " + side + " x " + side + " blocks around here are yours. Claim outward from it like your first land.";
    }

    /** Later uses: set the altar down again, only in the player's own land. Null on success. */
    public static @Nullable String moveAltar(ServerPlayer player, BlockPos clicked, Direction face) {
        BlockPos at = altarSpot(player, clicked, face);
        if (at == null) return "There's no room for the altar there.";
        if (!player.getUUID().equals(Claims.owner(Claims.cellAt(at)))) return "The Founding Altar can only stand in your own land.";
        player.level().setBlockAndUpdate(at, ClaimEvents.FOUNDING_ALTAR.get().defaultBlockState());
        player.sendSystemMessage(Component.literal("The Founding Altar stands here now."));
        return null;
    }

    /** Where the altar goes: in the clicked block if it can be replaced (grass, snow), else on the clicked face. */
    private static @Nullable BlockPos altarSpot(ServerPlayer player, BlockPos clicked, Direction face) {
        var level = player.level();
        if (level.getBlockState(clicked).canBeReplaced()) return clicked;
        BlockPos next = clicked.relative(face);
        return level.getBlockState(next).canBeReplaced() ? next : null;
    }
}
