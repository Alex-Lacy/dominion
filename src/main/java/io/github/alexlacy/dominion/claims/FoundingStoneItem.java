package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.CellPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Use on the ground to found your territory: the cell you clicked and the 8 around it become yours. */
public final class FoundingStoneItem extends Item {
    public FoundingStoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        String problem = Claims.found(player, context.getClickedPos());
        if (problem != null) {
            player.sendSystemMessage(Component.literal(problem));
            return InteractionResult.FAIL;
        }
        if (!player.isCreative()) context.getItemInHand().shrink(1);
        CellPos c = Claims.cellAt(context.getClickedPos());
        int side = Claims.session().layout().cellBlocks();
        player.sendSystemMessage(Component.literal("Territory founded: 9 cells of " + side + " x " + side
                + " blocks around here are yours. Use /claim to see what the next cell costs."));
        var loc = io.github.alexlacy.dominion.scarcity.GrowthRules.locator(player.level());
        if (loc != null && io.github.alexlacy.dominion.DominionConfig.SETTLER_SUPPLIES.getAsBoolean()) {
            var kit = SettlerKit.forPlace(loc, context.getClickedPos().getX(), context.getClickedPos().getZ());
            SettlerKit.give(player, kit);
            player.sendSystemMessage(Component.literal("Settler's supplies: " + SettlerKit.describe(kit) + "."));
        }
        return InteractionResult.SUCCESS_SERVER;
    }
}
