package io.github.alexlacy.dominion.claims;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/** The trading post: set in your land (on its edge if tradingPostOnBorder is on), it lets a visitor and you swap goods safely. See {@link TradingPostBlockEntity}. */
public class TradingPostBlock extends Block implements EntityBlock {
    /** How close to the border (in blocks) the post must stand. */
    public static final int BORDER_REACH = 2;

    public TradingPostBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TradingPostBlockEntity(pos, state);
    }

    /** Is pos in claimed land within BORDER_REACH blocks of land that isn't the same owner's? */
    public static boolean onBorder(BlockPos pos) {
        UUID owner = Claims.owner(Claims.cellAt(pos));
        if (owner == null) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= BORDER_REACH; i++) {
                if (!owner.equals(Claims.owner(Claims.cellAt(pos.relative(d, i))))) return true;
            }
        }
        return false;
    }

    /** Why a trading post can't go here, or null. */
    public static @Nullable String whyNot(Player player, BlockPos pos) {
        if (Claims.session() == null) return "Trading posts only work in a Dominion world.";
        if (player.level().dimension() != Level.OVERWORLD) return "Trading posts only work in the overworld.";
        UUID owner = Claims.owner(Claims.cellAt(pos));
        if (owner == null) return "A trading post goes in your own land.";
        if (io.github.alexlacy.dominion.DominionConfig.TRADING_POST_ON_BORDER.getAsBoolean() && !onBorder(pos)) return "A trading post must stand on the border of the land, within " + BORDER_REACH + " blocks of its edge.";
        return null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Player player = ctx.getPlayer();
        if (player instanceof ServerPlayer sp) {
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
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof TradingPostBlockEntity post) open(sp, post);
        return InteractionResult.SUCCESS;
    }

    public static void open(ServerPlayer sp, TradingPostBlockEntity post) {
        UUID owner = post.landOwner();
        if (owner == null) {
            sp.sendSystemMessage(Component.literal("This post's land is wilderness now: nobody trades here.").withStyle(ChatFormatting.RED));
            return;
        }
        boolean asOwner = owner.equals(sp.getUUID());
        String why = post.join(sp, asOwner);
        if (why != null) {
            sp.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.YELLOW));
            return;
        }
        String ownerName = Claims.nameOf(owner);
        String visitorName = post.visitorName();
        BlockPos at = post.getBlockPos();
        sp.openMenu(new SimpleMenuProvider((id, inv, who) -> new TradingPostMenu(id, inv, post, asOwner, ownerName, visitorName),
                        Component.literal("Trading post of " + ownerName)),
                buf -> {
                    buf.writeBlockPos(at);
                    buf.writeBoolean(asOwner);
                    buf.writeUtf(ownerName);
                    buf.writeUtf(visitorName);
                });
        // openMenu may refuse (e.g. a screen it can't close); don't leave a ghost viewer behind.
        if (!(sp.containerMenu instanceof TradingPostMenu)) post.leave(sp, asOwner);
    }
}
