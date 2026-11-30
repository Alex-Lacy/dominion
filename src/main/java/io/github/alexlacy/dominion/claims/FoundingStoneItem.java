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
 * Founding Altar is set down there as its heart. Those nine cells are tied to the altar: they're never deeded,
 * bought or sold, and the altar can only stand in them. Mining the altar gives the stone back; if it isn't set
 * down again within altarGraceHours, the territory starts to decay. A second start needs an Outpost Stone.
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
            player.sendSystemMessage(Component.literal(OUTPOST_HINT).withStyle(net.minecraft.ChatFormatting.YELLOW));
            return InteractionResult.FAIL;
        }
        String problem = founded ? moveAltar(player, clicked, context.getClickedFace()) : found(player, clicked, context.getClickedFace());
        if (problem != null) {
            player.sendSystemMessage(Component.literal(problem).withStyle(net.minecraft.ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        if (!player.isCreative()) context.getItemInHand().shrink(1);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** First use: found the territory, set down the altar, hand out settler's supplies. Null on success. */
    static @Nullable String found(ServerPlayer player, BlockPos clicked, Direction face) {
        BlockPos at = altarSpot(player, clicked, face);
        if (at == null) return "There's no room for the Founding Altar there.";
        String problem = Claims.found(player, at);
        if (problem != null) return problem;
        player.level().setBlockAndUpdate(at, ClaimEvents.FOUNDING_ALTAR.get().defaultBlockState());
        var st = Claims.session().state();
        st.placeAltar(st.anchorOf(Claims.cellAt(at)), at);
        int side = Claims.session().layout().cellBlocks();
        player.sendSystemMessage(Component.literal("Territory founded: 9 cells of " + side + " x " + side
                + " blocks around here are yours, and the Founding Altar marks its heart. To see what the cells around you cost, use your claim table or type /claim map.").withStyle(net.minecraft.ChatFormatting.GREEN));
        var loc = io.github.alexlacy.dominion.scarcity.GrowthRules.locator(player.level());
        // A refounded territory gets no second kit: otherwise /dominion refound would hand out free supplies twice.
        if (loc != null && io.github.alexlacy.dominion.DominionConfig.SETTLER_SUPPLIES.getAsBoolean() && !st.hasRefounded(player.getUUID())) {
            var kit = SettlerKit.forPlace(loc, clicked.getX(), clicked.getZ());
            SettlerKit.give(player, kit);
            player.sendSystemMessage(Component.literal("Settler's supplies: " + SettlerKit.describe(kit) + ".").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return null;
    }

    /** What the Founding Stone says when used outside your land once you have some. */
    public static final String OUTPOST_HINT = "The Founding Stone only works in your own land now. For a second start far from home, craft an Outpost Stone: "
            + "a nether star in the middle, netherite ingots left and right, end stone above and below, and echo shards in the corners.";

    /** Later uses: set the altar down again, only in the player's own founding cells, and only if it isn't standing. Null on success. */
    public static @Nullable String moveAltar(ServerPlayer player, BlockPos clicked, Direction face) {
        BlockPos at = altarSpot(player, clicked, face);
        if (at == null) return "There's no room for the altar there.";
        return setDown(player, at, true);
    }

    /** Sets a home (or outpost) altar down at pos, in that 3x3 of the player's. Null on success. */
    static @Nullable String setDown(ServerPlayer player, BlockPos at, boolean home) {
        var st = Claims.requireSession().state();
        var a = st.anchorOf(Claims.cellAt(at));
        String what = home ? "The Founding Altar" : "An outpost's altar";
        if (a == null || !a.owner.equals(player.getUUID()) || a.home != home || !player.getUUID().equals(Claims.owner(Claims.cellAt(at)))) {
            return what + " can only stand in " + (home ? "your founding cells (the 3 x 3 where you started)." : "that outpost's own cell.");
        }
        if (a.altar != null && player.level().getBlockState(a.altar).is(home ? ClaimEvents.FOUNDING_ALTAR.get() : ClaimEvents.OUTPOST_ALTAR.get())) {
            return "That altar already stands at " + a.altar.toShortString() + ".";
        }
        player.level().setBlockAndUpdate(at, (home ? ClaimEvents.FOUNDING_ALTAR.get() : ClaimEvents.OUTPOST_ALTAR.get()).defaultBlockState());
        st.placeAltar(a, at);
        player.sendSystemMessage(Component.literal((home ? "The Founding Altar" : "The outpost altar") + " stands here now; your land is safe.").withStyle(net.minecraft.ChatFormatting.GREEN));
        return null;
    }

    /** Where the altar goes: in the clicked block if it can be replaced (grass, snow), else on the clicked face. */
    static @Nullable BlockPos altarSpot(ServerPlayer player, BlockPos clicked, Direction face) {
        var level = player.level();
        if (level.getBlockState(clicked).canBeReplaced()) return clicked;
        BlockPos next = clicked.relative(face);
        return level.getBlockState(next).canBeReplaced() ? next : null;
    }
}
