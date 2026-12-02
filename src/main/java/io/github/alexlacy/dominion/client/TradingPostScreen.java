package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.claims.TradingPostMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The trading post: the owner's two rows on top, the visitor's two rows below, your pack at the bottom. Drawn
 * with plain fills so it needs no texture. Your own side is framed in gold; the other side is for looking.
 */
public class TradingPostScreen extends AbstractContainerScreen<TradingPostMenu> {
    private Button accept;

    public TradingPostScreen(TradingPostMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, TradingPostMenu.INV_Y + 82);
        inventoryLabelY = TradingPostMenu.INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        accept = Button.builder(Component.literal("Accept"), b -> {
                    if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
                })
                .bounds(leftPos + 108, topPos + TradingPostMenu.VISITOR_Y + 38, 60, 16)
                .tooltip(Tooltip.create(Component.literal("When both of you accept, the two sides swap. Any change to either side takes both accepts back. Worth is on the scale claim prices use: goods a claim can ask for have a worth, everything else counts as other.")))
                .build();
        addRenderableWidget(accept);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        boolean mine = menu.asOwner ? menu.ownerAccepts() : menu.visitorAccepts();
        accept.setMessage(Component.literal(mine ? "Accepted" : "Accept").withStyle(mine ? ChatFormatting.GREEN : ChatFormatting.WHITE));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFFC6C6C6);
        g.outline(x, y, imageWidth, imageHeight, 0xFF555555);
        // Your side gets a gold frame.
        int myY = menu.asOwner ? TradingPostMenu.OWNER_Y : TradingPostMenu.VISITOR_Y;
        g.fill(x + 5, y + myY - 3, x + 171, y + myY + 39, 0xFFE0B040);
        g.fill(x + 6, y + myY - 2, x + 170, y + myY + 38, 0xFFC6C6C6);
        for (Slot s : menu.slots) {
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF373737);
            g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, 0xFF8B8B8B);
        }
    }

    /** The worth label for the side whose slots start at this index. */
    private String worth(int firstSlot) {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        for (int i = firstSlot; i < firstSlot + TradingPostMenu.SIDE; i++) {
            net.minecraft.world.item.ItemStack stack = menu.slots.get(i).getItem();
            if (stack.isEmpty()) continue;
            counts.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
        }
        return io.github.alexlacy.dominion.core.TradeWorth.of(counts, io.github.alexlacy.dominion.claims.Claims.economy()).label();
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int dark = 0xFF404040;
        String visitor = menu.visitorName.isEmpty() ? "Visitor" : menu.visitorName;
        // What each side is worth on the claim-price scale, at the right of its heading; the name gets the rest.
        String ownerWorth = worth(0), visitorWorth = worth(TradingPostMenu.SIDE);
        int ownerRoom = 160 - (ownerWorth.isEmpty() ? 0 : font.width(ownerWorth) + 6);
        int visitorRoom = 160 - (visitorWorth.isEmpty() ? 0 : font.width(visitorWorth) + 6);
        g.text(font, Component.literal(Fit.trim(font, menu.ownerName + "'s side" + (menu.asOwner ? " (yours)" : ""), ownerRoom)), 8, TradingPostMenu.OWNER_Y - 11, dark, false);
        g.text(font, Component.literal(Fit.trim(font, menu.asOwner ? "Visitor" : visitor + " (yours)", visitorRoom)), 8, TradingPostMenu.VISITOR_Y - 11, dark, false);
        g.text(font, Component.literal(ownerWorth), 168 - font.width(ownerWorth), TradingPostMenu.OWNER_Y - 11, 0xFF1F5F9F, false);
        g.text(font, Component.literal(visitorWorth), 168 - font.width(visitorWorth), TradingPostMenu.VISITOR_Y - 11, 0xFF1F5F9F, false);
        int sy = TradingPostMenu.VISITOR_Y + 42;
        g.text(font, Component.literal(Fit.trim(font, "Owner: " + (menu.ownerAccepts() ? "accepted" : "not yet"), 96)).withStyle(menu.ownerAccepts() ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_GRAY), 8, sy - 4, dark, false);
        g.text(font, Component.literal(Fit.trim(font, "Visitor: " + (menu.visitorAccepts() ? "accepted" : "not yet"), 96)).withStyle(menu.visitorAccepts() ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_GRAY), 8, sy + 6, dark, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, dark, false);
    }
}
