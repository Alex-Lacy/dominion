package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/**
 * Crafted late in the game (nether star, netherite, echo shards, end stone). Used on the ground far from every
 * territory, it founds an outpost, a second start of 9 cells, and becomes that outpost's altar. Like the
 * Founding Altar it's the outpost's deed: mining it gives the stone back, the 9 cells are never bought or sold,
 * and if it isn't set down again in them within altarGraceHours, the outpost decays. The usual founding gap
 * from other players' land applies, and it can't go right beside your own land (claim that instead).
 */
public final class OutpostStoneItem extends Item {
    public OutpostStoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        String msg = use(player, context.getClickedPos(), context.getClickedFace());
        boolean ok = msg.startsWith(FOUNDED) || msg.startsWith(RESTORED);
        player.sendSystemMessage(Component.literal(msg).withStyle(ok ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
        if (!ok) return InteractionResult.FAIL;
        if (!player.isCreative()) context.getItemInHand().shrink(1);
        return InteractionResult.SUCCESS_SERVER;
    }

    static final String FOUNDED = "Outpost founded", RESTORED = "Outpost altar restored";

    /** In one of your outposts whose altar is down: set it back. Elsewhere: found a new outpost. */
    public static String use(ServerPlayer player, BlockPos clicked, Direction face) {
        BlockPos at = FoundingStoneItem.altarSpot(player, clicked, face);
        if (at == null) return "There's no room for the outpost altar there.";
        var s = Claims.session();
        if (s != null) {
            var a = s.state().anchorOf(Claims.cellAt(at));
            if (a != null && !a.home && a.owner.equals(player.getUUID())) {
                String problem = FoundingStoneItem.setDown(player, at, false);
                return problem == null ? RESTORED + "." : problem;
            }
        }
        return found(player, at);
    }

    /** Founds the outpost with its altar at; returns what to tell the player (starts with "Outpost founded" on success). */
    public static String found(ServerPlayer player, BlockPos at) {
        String problem = Claims.foundOutpost(player, at);
        if (problem != null) return problem;
        player.level().setBlockAndUpdate(at, ClaimEvents.OUTPOST_ALTAR.get().defaultBlockState());
        var st = Claims.session().state();
        st.placeAltar(st.anchorOf(Claims.cellAt(at)), at);
        int side = Claims.session().layout().cellBlocks();
        return FOUNDED + ": 9 cells of " + side + " x " + side + " blocks around here are yours, and the stone stands as their altar. "
                + "Claim outward from it like your first land. Mining the altar gives the stone back, but the outpost decays unless it's set down again.";
    }
}
