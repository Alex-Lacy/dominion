package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The claim table's deed tray: one row of nine slots. A deed bought at the table lands here (or in the buyer's
 * pack if the tray is full). It is a plain vanilla chest row, so it needs no screen of its own. Breaking the
 * table drops what's in the tray, deeds included, so they stay live.
 */
public class ClaimTableBlockEntity extends BlockEntity {
    public static final int SLOTS = 9;
    private final SimpleContainer tray = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            ClaimTableBlockEntity.this.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return level != null && level.getBlockEntity(worldPosition) == ClaimTableBlockEntity.this
                    && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64;
        }
    };

    public ClaimTableBlockEntity(BlockPos pos, BlockState state) {
        super(ClaimEvents.CLAIM_TABLE_ENTITY.get(), pos, state);
    }

    /** The table's block entity, made on the spot for a table placed before tables had deed trays. */
    public static @org.jspecify.annotations.Nullable ClaimTableBlockEntity at(net.minecraft.world.level.Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ClaimTableBlockEntity be) return be;
        BlockState state = level.getBlockState(pos);
        if (!state.is(ClaimEvents.CLAIM_TABLE.get())) return null;
        ClaimTableBlockEntity be = new ClaimTableBlockEntity(pos, state);
        level.setBlockEntity(be);
        return level.getBlockEntity(pos) instanceof ClaimTableBlockEntity made ? made : null;
    }

    public SimpleContainer tray() {
        return tray;
    }

    /** Puts a deed in the first free slot. False if the tray is full. */
    public boolean offer(ItemStack deed) {
        for (int i = 0; i < SLOTS; i++) {
            if (tray.getItem(i).isEmpty()) {
                tray.setItem(i, deed);
                return true;
            }
        }
        return false;
    }

    public void openTray(ServerPlayer p) {
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new ChestMenu(MenuType.GENERIC_9x1, id, inv, tray, 1),
                Component.literal("Claim table: deed tray")));
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) Containers.dropContents(level, pos, tray);
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        tray.clearContent();
        ContainerHelper.loadAllItems(in, tray.getItems());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, tray.getItems());
    }
}
