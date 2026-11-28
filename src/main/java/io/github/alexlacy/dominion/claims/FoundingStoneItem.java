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
 * the stone sets the altar down again anywhere in it. A second start far from home needs a crafted Outpost
 * Stone instead.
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
        String problem = Claims.found(player, clicked);
        if (problem != null) return problem;
        BlockPos at = altarSpot(player, clicked, face);
        if (at != null) player.level().setBlockAndUpdate(at, ClaimEvents.FOUNDING_ALTAR.get().defaultBlockState());
        int side = Claims.session().layout().cellBlocks();
        player.sendSystemMessage(Component.literal("Territory founded: 9 cells of " + side + " x " + side
                + " blocks around here are yours, and the Founding Altar marks its heart. To see what the cells around you cost, use your claim table or type /claim map.").withStyle(net.minecraft.ChatFormatting.GREEN));
        var loc = io.github.alexlacy.dominion.scarcity.GrowthRules.locator(player.level());
        if (loc != null && io.github.alexlacy.dominion.DominionConfig.SETTLER_SUPPLIES.getAsBoolean()) {
            var kit = SettlerKit.forPlace(loc, clicked.getX(), clicked.getZ());
            SettlerKit.give(player, kit);
            player.sendSystemMessage(Component.literal("Settler's supplies: " + SettlerKit.describe(kit) + ".").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return null;
    }

    /** What the Founding Stone says when used outside your land once you have some. */
    public static final String OUTPOST_HINT = "The Founding Stone only works in your own land now. For a second start far from home, craft an Outpost Stone: "
            + "a nether star in the middle, netherite ingots left and right, end stone above and below, and echo shards in the corners.";

    /** Later uses: set the altar down again, only in the player's own land. Null on success. */
    public static @Nullable String moveAltar(ServerPlayer player, BlockPos clicked, Direction face) {
        BlockPos at = altarSpot(player, clicked, face);
        if (at == null) return "There's no room for the altar there.";
        if (!player.getUUID().equals(Claims.owner(Claims.cellAt(at)))) return "The Founding Altar can only stand in your own land.";
        player.level().setBlockAndUpdate(at, ClaimEvents.FOUNDING_ALTAR.get().defaultBlockState());
        player.sendSystemMessage(Component.literal("The Founding Altar stands here now.").withStyle(net.minecraft.ChatFormatting.GRAY));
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
