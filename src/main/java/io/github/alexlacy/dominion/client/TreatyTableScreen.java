package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.claims.TreatyDraftPayload;
import io.github.alexlacy.dominion.claims.TreatyEditPayload;
import io.github.alexlacy.dominion.claims.TreatyTableMenu;
import io.github.alexlacy.dominion.core.Treaty;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The treaty table: paper slot and tier at the top, what the tier allows, the terms, then Sign. The owner edits;
 * the guest reads. Both sign the same draft to make the treaty.
 */
public class TreatyTableScreen extends AbstractContainerScreen<TreatyTableMenu> {
    private Button tierButton, sign;
    private EditBox termsBox;

    public TreatyTableScreen(TreatyTableMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, TreatyTableMenu.INV_Y + 82);
        inventoryLabelY = TreatyTableMenu.INV_Y - 11;
    }

    /** The server sent the draft (the owner changed it, or a guest came or went). */
    public static void onDraft(TreatyDraftPayload msg) {
        if (!(Minecraft.getInstance().gui.screen() instanceof TreatyTableScreen s)) return;
        s.menu.terms = msg.terms();
        s.menu.guestName = msg.guestName();
        if (s.termsBox != null && (!s.menu.asHost || !s.termsBox.isFocused()) && !s.termsBox.getValue().equals(msg.terms())) s.termsBox.setValue(msg.terms());
    }

    @Override
    protected void init() {
        super.init();
        tierButton = Button.builder(Component.literal("Tier"), b -> click(1))
                .bounds(leftPos + 30, topPos + TreatyTableMenu.PAPER_Y - 1, 138, 18)
                .tooltip(Tooltip.create(Component.literal(menu.asHost ? "Click for the next tier." : "The owner picks the tier."))).build();
        tierButton.active = menu.asHost;
        addRenderableWidget(tierButton);
        termsBox = new EditBox(font, leftPos + 8, topPos + 74, 160, 14, Component.literal("Terms"));
        termsBox.setMaxLength(Treaty.MAX_TERMS);
        termsBox.setValue(menu.terms);
        termsBox.setEditable(menu.asHost);
        termsBox.setResponder(text -> {
            if (menu.asHost && !text.equals(menu.terms)) {
                menu.terms = text;
                ClientPacketDistributor.sendToServer(new TreatyEditPayload(menu.tier().ordinal(), text));
            }
        });
        addRenderableWidget(termsBox);
        sign = Button.builder(Component.literal("Sign"), b -> click(0))
                .bounds(leftPos + 8, topPos + 92, 70, 16)
                .tooltip(Tooltip.create(Component.literal("When you both sign, the paper becomes two copies of the treaty, one each. Any change to the draft takes both signatures back.")))
                .build();
        addRenderableWidget(sign);
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    /** While typing terms, keys go to the box (so E doesn't close the screen). */
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (termsBox != null && termsBox.isFocused() && event.keycode() != 27 /* SDL escape */) {
            return termsBox.keyPressed(event) || termsBox.canConsumeInput() || super.keyPressed(event);
        }
        return super.keyPressed(event);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        tierButton.setMessage(Component.literal("Tier: " + menu.tier().title()));
        boolean mine = menu.asHost ? menu.hostSigned() : menu.guestSigned();
        sign.setMessage(Component.literal(mine ? "Signed" : "Sign").withStyle(mine ? ChatFormatting.GREEN : ChatFormatting.WHITE));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFFC6C6C6);
        g.outline(x, y, imageWidth, imageHeight, 0xFF555555);
        for (Slot s : menu.slots) {
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF373737);
            g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, 0xFF8B8B8B);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int dark = 0xFF404040;
        g.text(font, title, titleLabelX, titleLabelY, dark, false);
        String guest = menu.guestName.isEmpty() ? "a guest" : menu.guestName;
        g.textWithWordWrap(font, Component.literal(guest + " may use " + menu.tier().allows + " in " + menu.hostName + "'s land."), 8, 42, 160, dark, false);
        g.text(font, Component.literal(menu.asHost ? "Terms (yours to write; not enforced):" : "Terms (the owner writes them):"), 8, 64, dark, false);
        g.text(font, Component.literal("Owner: " + (menu.hostSigned() ? "signed" : "not yet")).withStyle(menu.hostSigned() ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_GRAY), 84, 92, dark, false);
        g.text(font, Component.literal((menu.guestName.isEmpty() ? "Guest: none here" : menu.guestName + ": " + (menu.guestSigned() ? "signed" : "not yet")))
                .withStyle(menu.guestSigned() ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_GRAY), 84, 102, dark, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, dark, false);
    }
}
