package io.github.alexlacy.dominion.siege;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** The siege camp: a tent with a pennant, a fire and supplies. Right-click to see how the siege goes and to stock or raid its food. */
public class SiegeCampBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Shapes.box(0, 0, 0, 1, 12 / 16.0, 1);   // the tent's ridge

    public SiegeCampBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SiegeCampBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP_ENTITY.get()) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<SiegeCampBlockEntity>) (l, p, s, be) -> be.tick();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            String why = Sieges.whyNot(sp, ctx.getClickedPos());
            if (why != null) {
                sp.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.RED));
                // The client already took the camp from the hand when it guessed the placement would work: resend the
                // inventory so it shows the camp is still there.
                sp.level().getServer().execute(() -> sp.containerMenu.sendAllDataToRemote());
                return null;
            }
        } else if (ctx.getPlayer() == null) {
            return null; // dispensers and the like can't start a siege
        }
        return super.getStateForPlacement(ctx);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof SiegeCampBlockEntity camp) start(sp, camp);
    }

    /** Begins the siege from this camp (the placement rules have already passed). */
    public static void start(ServerPlayer attacker, SiegeCampBlockEntity camp) {
        var target = Sieges.targetFor(camp.getBlockPos(), attacker.getUUID());
        if (target == null) return;
        var defender = io.github.alexlacy.dominion.claims.Claims.owner(target);
        camp.begin(attacker.getUUID(), defender, target);
        Sieges.start(attacker.level().getServer(), new Sieges.Camp(attacker.getUUID(), defender, camp.getBlockPos(), target));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof SiegeCampBlockEntity camp) {
            sp.sendSystemMessage(Component.literal(camp.status()).withStyle(ChatFormatting.GOLD));
            sp.openMenu(new SimpleMenuProvider((id, inv, who) -> new ChestMenu(MenuType.GENERIC_9x1, id, inv, camp.supplies(), 1),
                    Component.literal("Siege camp supplies")));
        }
        return InteractionResult.SUCCESS;
    }
}
