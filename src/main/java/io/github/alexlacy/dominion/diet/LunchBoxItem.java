package io.github.alexlacy.dominion.diet;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * A lunch box: 4 slots of food, filled like a bundle (click food onto it; right-click it on an empty slot or with an
 * empty cursor to take food out). Out of combat it feeds you on its own (see {@link LunchBox}); right-click eats its
 * pick at normal eating speed, and shift + right-click switches auto-feed off and on.
 */
public class LunchBoxItem extends Item {
    public LunchBoxItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack box, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
        if (!slot.allowModification(player)) return false;
        if (!other.isEmpty()) {
            if (!LunchBox.accepts(other)) return false;
            int before = other.getCount();
            LunchBox.insert(box, other);
            if (other.getCount() != before) LunchBox.rustle(player);
            return true;
        }
        if (action != ClickAction.SECONDARY) return false;
        ItemStack out = LunchBox.takeLast(box);
        if (out.isEmpty()) return false;
        access.set(out);
        LunchBox.rustle(player);
        return true;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack box, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        ItemStack there = slot.getItem();
        if (there.isEmpty()) {
            ItemStack out = LunchBox.takeLast(box);
            if (out.isEmpty()) return false;
            ItemStack left = slot.safeInsert(out);
            if (!left.isEmpty()) LunchBox.insert(box, left);
            LunchBox.rustle(player);
            return true;
        }
        if (!LunchBox.accepts(there)) return false;
        ItemStack taken = slot.safeTake(there.getCount(), there.getMaxStackSize(), player);
        LunchBox.insert(box, taken);
        if (!taken.isEmpty()) slot.safeInsert(taken);
        LunchBox.rustle(player);
        return true;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack box = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            if (player instanceof ServerPlayer sp) {
                boolean on = !LunchBox.autoFeed(box);
                LunchBox.setAutoFeed(box, on);
                sp.sendOverlayMessage(Component.literal("Lunch box auto-feed " + (on ? "on" : "off") + ".").withStyle(ChatFormatting.GOLD));
            }
            return InteractionResult.SUCCESS;
        }
        if (LunchBox.contents(box).isEmpty() || !player.canEat(false)) return InteractionResult.FAIL;
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 32;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.EAT;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack box, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer p) LunchBox.feed(p, box, true);
        return box;
    }

    @Override
    public void appendHoverText(ItemStack box, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        int n = LunchBox.contents(box).size();
        out.accept(Component.literal(n + " of " + LunchBox.SLOTS + " slots used").withStyle(ChatFormatting.GRAY));
        out.accept(Component.literal("Auto-feed: " + (LunchBox.autoFeed(box) ? "on" : "off") + " (shift + right-click to switch)").withStyle(ChatFormatting.GRAY));
    }
}
