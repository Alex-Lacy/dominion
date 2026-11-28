package io.github.alexlacy.dominion.claims;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/** The treaty table: where a land's owner and a guest sign a treaty. See {@link TreatyTableBlockEntity}. */
public class TreatyTableBlock extends Block implements EntityBlock {
    public TreatyTableBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TreatyTableBlockEntity(pos, state);
    }

    public static @Nullable String whyNot(Player player, BlockPos pos) {
        if (Claims.session() == null) return "Treaty tables only work in a Dominion world.";
        if (player.level().dimension() != Level.OVERWORLD) return "Treaty tables only work in the overworld.";
        if (Claims.owner(Claims.cellAt(pos)) == null) return "A treaty table goes in your own land: treaties made at it hold there.";
        return null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            String why = whyNot(sp, ctx.getClickedPos());
            if (why != null) {
                sp.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.RED));
                return null;
            }
        }
        return super.getStateForPlacement(ctx);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof TreatyTableBlockEntity table) open(sp, table);
        return InteractionResult.SUCCESS;
    }

    public static void open(ServerPlayer sp, TreatyTableBlockEntity table) {
        UUID owner = table.landOwner();
        if (owner == null) {
            sp.sendSystemMessage(Component.literal("This table's land is wilderness now: treaties are made in someone's land.").withStyle(ChatFormatting.RED));
            return;
        }
        boolean asHost = owner.equals(sp.getUUID());
        String why = table.join(sp, asHost);
        if (why != null) {
            sp.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.YELLOW));
            return;
        }
        String hostName = Claims.nameOf(owner);
        BlockPos at = table.getBlockPos();
        sp.openMenu(new SimpleMenuProvider((id, inv, who) -> new TreatyTableMenu(id, inv, table, asHost, hostName),
                        Component.literal("Treaty table: " + hostName + "'s land")),
                buf -> {
                    buf.writeBlockPos(at);
                    buf.writeBoolean(asHost);
                    buf.writeUtf(hostName);
                    buf.writeVarInt(table.tier().ordinal());
                    buf.writeUtf(table.terms());
                    buf.writeUtf(table.guestName());
                });
        if (!(sp.containerMenu instanceof TreatyTableMenu)) table.leave(sp, asHost);
    }
}
