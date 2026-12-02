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
    /** Laid out from the text each tick, so it fits any font and GUI scale. */
    private java.util.List<String> descLines = java.util.List.of(), labelLines = java.util.List.of();
    private int descY = 42, labelY = 64, statusY = 92;
    private static final int TEXT_W = 160, STATUS_X = 84, STATUS_W = 176 - 84 - 6;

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
        layout();
    }

    /** Tier text, terms label, terms box, then Sign and the two signatures, each below the last. */
    private void layout() {
        String guest = menu.guestName.isEmpty() ? "a guest" : menu.guestName;
        descLines = Fit.wrap(font, guest + " may use " + menu.tier().allows + " in " + menu.hostName + "'s land.", TEXT_W);
        labelLines = Fit.wrap(font, menu.asHost ? "Your terms (not enforced):" : "Terms (the owner writes them):", TEXT_W);
        // Everything down to the signatures has to end above the "Inventory" label: a long description is cut to fit.
        int lines = (inventoryLabelY - 2 - (TreatyTableMenu.PAPER_Y + 21) - 2 - labelLines.size() * (font.lineHeight + 1) - 17 - 2 * (font.lineHeight + 1)) / (font.lineHeight + 1);
        if (descLines.size() > Math.max(1, lines)) {
            descLines = new java.util.ArrayList<>(descLines.subList(0, Math.max(1, lines)));
            descLines.set(descLines.size() - 1, Fit.trim(font, descLines.get(descLines.size() - 1) + " ...", TEXT_W - 1));
        }
        int lh = font.lineHeight + 1;
        int y = TreatyTableMenu.PAPER_Y + 21;
        descY = y;
        y += descLines.size() * lh + 2;
        labelY = y;
        y += labelLines.size() * lh;
        termsBox.setY(topPos + y);
        y += 17;
        sign.setY(topPos + y);
        statusY = y;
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
        layout();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        int x = leftPos, y = topPos;
        Frames.panel(g, x, y, imageWidth, imageHeight);
        for (Slot s : menu.slots) Frames.slot(g, x + s.x, y + s.y);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int dark = 0xFF404040;
        g.text(font, Component.literal(Fit.trim(font, title.getString(), TEXT_W)), titleLabelX, titleLabelY, dark, false);
        int lh = font.lineHeight + 1;
        for (int i = 0; i < descLines.size(); i++) g.text(font, Component.literal(descLines.get(i)), 8, descY + i * lh, dark, false);
        for (int i = 0; i < labelLines.size(); i++) g.text(font, Component.literal(labelLines.get(i)), 8, labelY + i * lh, dark, false);
        String owner = Fit.trim(font, "Owner: " + (menu.hostSigned() ? "signed" : "not yet"), STATUS_W);
        String guestLine = Fit.trim(font, menu.guestName.isEmpty() ? "Guest: none here" : menu.guestName + ": " + (menu.guestSigned() ? "signed" : "not yet"), STATUS_W);
        g.text(font, Component.literal(owner).withStyle(menu.hostSigned() ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_GRAY), STATUS_X, statusY, dark, false);
        g.text(font, Component.literal(guestLine).withStyle(menu.guestSigned() ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_GRAY), STATUS_X, statusY + lh, dark, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, dark, false);
    }
}
