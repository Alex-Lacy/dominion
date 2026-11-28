package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/**
 * Crafted late in the game (nether star, netherite, echo shards, end stone): used on the ground far from
 * every territory, it founds an outpost, a second start of 9 cells, and is used up. The usual founding gap
 * from other players' land applies, and it can't go right beside your own land (claim that instead).
 */
public final class OutpostStoneItem extends Item {
    public OutpostStoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        String msg = found(player, context.getClickedPos());
        player.sendSystemMessage(Component.literal(msg).withStyle(msg.startsWith(FOUNDED) ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
        if (!msg.startsWith(FOUNDED)) return InteractionResult.FAIL;
        if (!player.isCreative()) context.getItemInHand().shrink(1);
        return InteractionResult.SUCCESS_SERVER;
    }

    static final String FOUNDED = "Outpost founded";

    /** Founds the outpost at clicked; returns what to tell the player (starts with "Outpost founded" on success). */
    public static String found(ServerPlayer player, BlockPos clicked) {
        String problem = Claims.foundOutpost(player, clicked);
        if (problem != null) return problem;
        int side = Claims.session().layout().cellBlocks();
        return FOUNDED + ": 9 cells of " + side + " x " + side + " blocks around here are yours. Claim outward from it like your first land.";
    }
}
