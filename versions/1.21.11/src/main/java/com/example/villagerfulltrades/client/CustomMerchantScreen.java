package com.example.villagerfulltrades.client;

import com.example.villagerfulltrades.VftLayout;
import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.net.ExecuteBatchPayload;
import com.example.villagerfulltrades.net.SelectTradePayload;
import com.example.villagerfulltrades.net.TakeResultPayload;
import com.example.villagerfulltrades.net.TradeEntry;
import com.example.villagerfulltrades.net.UnlockTradePayload;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jspecify.annotations.Nullable;

/**
 * Custom trade screen: 9x3 scrolling list with search, right-side trade area, unlock confirm dialog.
 */
public class CustomMerchantScreen extends AbstractContainerScreen<CustomMerchantMenu> {
    private static final Identifier SLOT_SPRITE = Identifier.withDefaultNamespace("container/slot");
    private static final Identifier SLOT_HIGHLIGHT_BACK = Identifier.withDefaultNamespace("container/slot_highlight_back");
    private static final Identifier SLOT_HIGHLIGHT_FRONT = Identifier.withDefaultNamespace("container/slot_highlight_front");
    private static final Identifier ARROW_SPRITE = Identifier.withDefaultNamespace("container/villager/trade_arrow");
    private static final Identifier SCROLLER_SPRITE = Identifier.withDefaultNamespace("widget/scroller");
    private static final Identifier SCROLLER_TRACK_SPRITE = Identifier.withDefaultNamespace("widget/scroller_background");
    private static final Identifier XP_BAR_BG_SPRITE = Identifier.withDefaultNamespace("container/villager/experience_bar_background");
    private static final Identifier XP_BAR_CURRENT_SPRITE = Identifier.withDefaultNamespace("container/villager/experience_bar_current");
    private static final Identifier BUTTON_SPRITE = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier BUTTON_HIGHLIGHTED_SPRITE = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final Identifier BUTTON_DISABLED_SPRITE = Identifier.withDefaultNamespace("widget/button_disabled");

    private static final int PANEL_BORDER = 0xFF262626;
    private static final int PANEL_TOP = 0xFFDDDDDD;
    private static final int PANEL_BOTTOM = 0xFFBDBDBD;
    private static final int PANEL_BEVEL_LIGHT = 0x55FFFFFF;
    private static final int PANEL_BEVEL_DARK = 0x33000000;
    private static final int PANEL_SHADOW = 0x40000000;
    private static final int TEXT_DARK = 0xFF404040;
    private static final int TEXT_RED = 0xFFAA0000;
    private static final int TEXT_GRAY = 0xFF606060;
    private static final int TEXT_GREEN = 0xFF1E7B1E;
    private static final int AVAILABLE_TINT = 0x5538B54A;
    private static final int LOCK_MASK = 0xC8B8B8B8;
    private static final int SOLD_OUT_MASK = 0xC0404040;
    private static final int SELECTED_OUTER = 0xFF2B2B2B;
    private static final int SELECTED_INNER = 0xFFFFD24D;
    private static final int XP_BAR_Y = 116;
    private static final int XP_BAR_W = 102;
    private static final int XP_BAR_H = 5;

    private static final int DIALOG_W = 220;
    private static final int DIALOG_H = 90;

    private final int entityId;
    private @Nullable EditBox searchBox;
    private @Nullable PurchaseButton confirmButton;
    private @Nullable PurchaseButton batchButton;
    private boolean draggingScrollbar;
    private int dragOffsetY;
    private boolean searchEditable = true;

    public CustomMerchantScreen(CustomMerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = VftLayout.IMAGE_WIDTH;
        this.imageHeight = VftLayout.IMAGE_HEIGHT;
        this.entityId = menu.vftEntityId();
        ClientTradeSync.INSTANCE.beginSession(this.entityId);
    }

    @Override
    protected void init() {
        super.init();
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        EditBox box = new EditBox(
                this.font,
                this.leftPos + VftLayout.SEARCH_X,
                this.topPos + VftLayout.SEARCH_Y,
                VftLayout.SEARCH_W,
                VftLayout.SEARCH_H,
                Component.literal("搜索交易")
        );
        box.setHint(Component.literal("搜索"));
        box.setMaxLength(64);
        box.setBordered(true);
        box.setValue(sync.query());
        box.setResponder(text -> ClientTradeSync.INSTANCE.setQuery(text));
        this.searchBox = box;
        this.addRenderableWidget(box);

        PurchaseButton confirm = new PurchaseButton(
                this.leftPos + VftLayout.TRADE_BTN_X,
                this.topPos + VftLayout.TRADE_BTN_Y,
                VftLayout.TRADE_BTN_W,
                VftLayout.TRADE_BTN_H,
                Component.literal("确认购买"),
                this::onConfirmPurchasePressed
        );
        this.confirmButton = confirm;
        this.addRenderableWidget(confirm);

        PurchaseButton batch = new PurchaseButton(
                this.leftPos + VftLayout.BATCH_BTN_X,
                this.topPos + VftLayout.TRADE_BTN_Y,
                VftLayout.BATCH_BTN_W,
                VftLayout.TRADE_BTN_H,
                Component.literal("持续购买"),
                this::onContinuousPurchasePressed
        );
        this.batchButton = batch;
        this.addRenderableWidget(batch);
        this.positionWidgets();
    }

    @Override
    protected void repositionElements() {
        super.repositionElements();
        this.leftPos = (this.width - this.imageWidth) / 2;
        this.topPos = (this.height - this.imageHeight) / 2;
        this.positionWidgets();
    }

    private void positionWidgets() {
        if (this.searchBox != null) {
            this.searchBox.setX(this.leftPos + VftLayout.SEARCH_X);
            this.searchBox.setY(this.topPos + VftLayout.SEARCH_Y);
        }
        if (this.confirmButton != null) {
            this.confirmButton.setX(this.leftPos + VftLayout.TRADE_BTN_X);
            this.confirmButton.setY(this.topPos + VftLayout.TRADE_BTN_Y);
        }
        if (this.batchButton != null) {
            this.batchButton.setX(this.leftPos + VftLayout.BATCH_BTN_X);
            this.batchButton.setY(this.topPos + VftLayout.TRADE_BTN_Y);
        }
    }

    @Override
    protected void containerTick() {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        sync.tick();
        boolean dialog = sync.dialogOpen();
        TradeEntry selected = sync.selectedEntry();
        boolean purchasable = !dialog
                && sync.state() == ClientTradeSync.State.READY
                && selected != null
                && selected.unlocked()
                && !selected.soldOut();
        if (this.confirmButton != null) {
            this.confirmButton.active = purchasable;
        }
        if (this.batchButton != null) {
            this.batchButton.active = purchasable;
        }
        if (this.searchBox != null) {
            boolean editable = !dialog;
            if (this.searchEditable != editable) {
                this.searchEditable = editable;
                this.searchBox.setEditable(editable);
            }
            if (dialog && this.searchBox.isFocused()) {
                this.clearFocus();
            }
        }
    }

    @Override
    public void removed() {
        super.removed();
        if (ClientTradeSync.INSTANCE.entityId() == this.entityId) {
            ClientTradeSync.INSTANCE.reset();
        }
    }

    // ------------------------------------------------------------------
    // Input handling
    // ------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        double mx = event.x();
        double my = event.y();
        if (sync.dialogOpen()) {
            this.handleDialogClick(mx, my, event);
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double lx = mx - this.leftPos;
            double ly = my - this.topPos;
            if (sync.state() == ClientTradeSync.State.READY
                    && lx >= VftLayout.SCROLL_X && lx < VftLayout.SCROLL_X + VftLayout.SCROLL_W
                    && ly >= VftLayout.SCROLL_Y && ly < VftLayout.SCROLL_Y + VftLayout.SCROLL_H) {
                this.startScrollbarDrag(my);
                return true;
            }
            if (lx >= VftLayout.LIST_X && lx < VftLayout.LIST_X + VftLayout.LIST_W
                    && ly >= VftLayout.LIST_Y && ly < VftLayout.LIST_Y + VftLayout.LIST_H) {
                this.handleListClick(lx, ly, event.hasShiftDown());
                return true;
            }
        }
        Slot previewSlot = this.menu.slots.get(CustomMerchantMenu.PREVIEW_SLOT);
        if (sync.state() == ClientTradeSync.State.READY && this.isOverSlot(previewSlot, mx, my)) {
            TradeEntry selected = sync.selectedEntry();
            if (selected != null && selected.unlocked() && !selected.soldOut()) {
                // Taking directly from the result slot behaves the same as clicking the "确认购买" button.
                ClientPlayNetworking.send(new TakeResultPayload(this.entityId, selected.tradeId(), TakeResultPayload.CONFIRM_PURCHASE));
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean isOverSlot(Slot slot, double mouseX, double mouseY) {
        return mouseX >= this.leftPos + slot.x && mouseX < this.leftPos + slot.x + 16
                && mouseY >= this.topPos + slot.y && mouseY < this.topPos + slot.y + 16;
    }

    private void handleListClick(double lx, double ly, boolean shift) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.state() != ClientTradeSync.State.READY) {
            return;
        }
        TradeEntry entry = this.listEntryAt(lx, ly);
        if (entry == null) {
            return;
        }
        if (!entry.unlocked()) {
            if (entry.soldOut()) {
                sync.showFeedback("该交易已售罄");
                return;
            }
            int cost = entry.unlockCostLevels();
            int currentLevel = this.minecraft.player == null ? 0 : this.minecraft.player.experienceLevel;
            if (currentLevel < cost) {
                sync.showFeedback(String.format(
                        "等级不足：解锁需要 %d 级经验（当前 %d 级，还差 %d 级）",
                        cost, currentLevel, cost - currentLevel
                ));
                return;
            }
            sync.openUnlockDialog(entry.tradeId(), cost);
            this.clearFocus();
            return;
        }
        if (entry.soldOut()) {
            sync.showFeedback("该交易已售罄");
            return;
        }
        int mode = shift ? SelectTradePayload.SHIFT_MAX_FILL : SelectTradePayload.SINGLE_FILL;
        ClientPlayNetworking.send(new SelectTradePayload(this.entityId, entry.tradeId(), mode));
    }

    private void onConfirmPurchasePressed() {
        TradeEntry selected = this.purchasableSelection();
        if (selected == null) {
            return;
        }
        ClientPlayNetworking.send(new TakeResultPayload(this.entityId, selected.tradeId(), TakeResultPayload.CONFIRM_PURCHASE));
    }

    private void onContinuousPurchasePressed() {
        TradeEntry selected = this.purchasableSelection();
        if (selected == null) {
            return;
        }
        ClientPlayNetworking.send(new ExecuteBatchPayload(this.entityId, selected.tradeId()));
    }

    private @Nullable TradeEntry purchasableSelection() {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.dialogOpen() || sync.state() != ClientTradeSync.State.READY) {
            return null;
        }
        TradeEntry selected = sync.selectedEntry();
        if (selected == null || !selected.unlocked() || selected.soldOut()) {
            return null;
        }
        return selected;
    }

    private void handleDialogClick(double mx, double my, MouseButtonEvent event) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return;
        }
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.unlockDialogWaiting()) {
            return;
        }
        double lx = mx - this.leftPos;
        double ly = my - this.topPos;
        int dx = this.dialogX();
        int dy = this.dialogY();
        int confirmX = dx + 20;
        int cancelX = dx + 116;
        int buttonY = dy + 62;
        if (lx >= confirmX && lx < confirmX + 84 && ly >= buttonY && ly < buttonY + 18) {
            int tradeId = sync.unlockDialogTradeId();
            sync.markUnlockWaiting();
            ClientPlayNetworking.send(new UnlockTradePayload(this.entityId, tradeId));
        } else if (lx >= cancelX && lx < cancelX + 84 && ly >= buttonY && ly < buttonY + 18) {
            sync.cancelUnlockDialog();
        }
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (ClientTradeSync.INSTANCE.dialogOpen()) {
            return true;
        }
        if (this.draggingScrollbar) {
            this.draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (ClientTradeSync.INSTANCE.dialogOpen()) {
            return true;
        }
        if (this.draggingScrollbar) {
            this.updateScrollbarDrag(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.dialogOpen()) {
            return true;
        }
        double lx = x - this.leftPos;
        double ly = y - this.topPos;
        if (sync.state() == ClientTradeSync.State.READY
                && lx >= VftLayout.LIST_X && lx < VftLayout.LIST_X + VftLayout.LIST_W
                && ly >= VftLayout.LIST_Y && ly < VftLayout.LIST_Y + VftLayout.LIST_H) {
            if (scrollY != 0.0) {
                sync.setScrollRow(sync.scrollRow() - (int) Math.signum(scrollY));
            }
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.dialogOpen()) {
            if (event.isEscape() && !sync.unlockDialogWaiting()) {
                sync.cancelUnlockDialog();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    // ------------------------------------------------------------------
    // Scrolling
    // ------------------------------------------------------------------

    private int scrollbarThumbHeight() {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int count = sync.filteredEntries().size();
        int contentRows = Math.max(1, (count + VftLayout.COLS - 1) / VftLayout.COLS);
        int totalRows = Math.max(VftLayout.ROWS, contentRows);
        return Math.max(10, VftLayout.SCROLL_H * VftLayout.ROWS / totalRows);
    }

    private void startScrollbarDrag(double mouseY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int max = sync.maxScrollRow();
        if (max <= 0) {
            return;
        }
        int trackY = this.topPos + VftLayout.SCROLL_Y;
        int trackH = VftLayout.SCROLL_H;
        int thumbH = this.scrollbarThumbHeight();
        int thumbY = trackY + (int) Math.round((trackH - thumbH) * (sync.scrollRow() / (double) max));
        this.draggingScrollbar = true;
        if (mouseY >= thumbY && mouseY <= thumbY + thumbH) {
            this.dragOffsetY = (int) (mouseY - thumbY);
        } else {
            this.dragOffsetY = thumbH / 2;
            this.updateScrollbarDrag(mouseY);
        }
    }

    private void updateScrollbarDrag(double mouseY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int max = sync.maxScrollRow();
        if (max <= 0) {
            return;
        }
        int trackY = this.topPos + VftLayout.SCROLL_Y;
        int trackH = VftLayout.SCROLL_H;
        int thumbH = this.scrollbarThumbHeight();
        double ratio = (mouseY - this.dragOffsetY - trackY) / (double) Math.max(1, trackH - thumbH);
        ratio = Mth.clamp(ratio, 0.0, 1.0);
        sync.setScrollRow((int) Math.round(ratio * max));
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float a) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int localX = mouseX - this.leftPos;
        int localY = mouseY - this.topPos;

        graphics.pose().pushMatrix();
        graphics.pose().translate(this.leftPos, this.topPos);
        this.renderPanels(graphics);
        this.renderList(graphics, localX, localY);
        this.renderTradeSlots(graphics, localX, localY);
        this.renderRightPanel(graphics);
        graphics.pose().popMatrix();

        if (this.searchBox != null) {
            this.searchBox.render(graphics, mouseX, mouseY, a);
        }
        if (this.confirmButton != null) {
            this.confirmButton.render(graphics, mouseX, mouseY, a);
        }
        if (this.batchButton != null) {
            this.batchButton.render(graphics, mouseX, mouseY, a);
        }

        if (sync.dialogOpen()) {
            this.renderDialog(graphics, mouseX, mouseY);
        }

        ItemStack carried = this.menu.getCarried();
        if (!carried.isEmpty()) {
            graphics.nextStratum();
            graphics.renderItem(carried, mouseX - 8, mouseY - 8);
            graphics.renderItemDecorations(this.font, carried, mouseX - 8, mouseY - 8);
        }

        if (!sync.dialogOpen()) {
            this.queueTooltips(graphics, mouseX, mouseY, localX, localY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // The whole background is drawn by render().
    }

    private void renderPanels(GuiGraphics graphics) {
        drawPanel(graphics, VftLayout.LEFT_PANEL_X, VftLayout.LEFT_PANEL_Y, VftLayout.LEFT_PANEL_W, VftLayout.LEFT_PANEL_H);
        drawPanel(graphics, VftLayout.RIGHT_PANEL_X, VftLayout.RIGHT_PANEL_Y, VftLayout.RIGHT_PANEL_W, VftLayout.RIGHT_PANEL_H);
        int invPanelX = VftLayout.INV_X - 8;
        int invPanelY = VftLayout.INV_LABEL_Y - 4;
        int invPanelW = 162 + 16;
        int invPanelH = (VftLayout.INV_Y + 58 + 18 + 6) - invPanelY;
        drawPanel(graphics, invPanelX, invPanelY, invPanelW, invPanelH);
        graphics.drawString(this.font, "物品栏", VftLayout.INV_X, VftLayout.INV_LABEL_Y, TEXT_DARK, false);
    }

    /** Vanilla-style raised panel: soft drop shadow, dark outline, vertical gradient fill and bevel edges. */
    private static void drawPanel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x + 2, y + h, x + w + 2, y + h + 2, PANEL_SHADOW);
        graphics.fill(x + w, y + 2, x + w + 2, y + h + 2, PANEL_SHADOW);
        graphics.fill(x, y, x + w, y + h, PANEL_BORDER);
        graphics.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, PANEL_TOP, PANEL_BOTTOM);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, PANEL_BEVEL_LIGHT);
        graphics.fill(x + 1, y + 1, x + 2, y + h - 1, PANEL_BEVEL_LIGHT);
        graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, PANEL_BEVEL_DARK);
        graphics.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, PANEL_BEVEL_DARK);
    }

    /** Recessed well used behind the trade grid. */
    private static void drawInset(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, 0xFF9C9C9C);
        graphics.fill(x, y, x + w - 1, y + 1, 0xFF6E6E6E);
        graphics.fill(x, y, x + 1, y + h - 1, 0xFF6E6E6E);
        graphics.fill(x + 1, y + h - 1, x + w, y + h, 0xFFE8E8E8);
        graphics.fill(x + w - 1, y + 1, x + w, y + h, 0xFFE8E8E8);
    }

    private void renderList(GuiGraphics graphics, int localMouseX, int localMouseY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        drawInset(graphics, VftLayout.LIST_X - 3, VftLayout.LIST_Y - 3, VftLayout.LIST_W + 6, VftLayout.LIST_H + 6);
        for (int row = 0; row < VftLayout.ROWS; row++) {
            for (int col = 0; col < VftLayout.COLS; col++) {
                int cx = VftLayout.LIST_X + col * VftLayout.CELL;
                int cy = VftLayout.LIST_Y + row * VftLayout.CELL;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, cx - 1, cy - 1, 18, 18);
            }
        }
        int centerX = VftLayout.LIST_X + VftLayout.LIST_W / 2;
        int centerY = VftLayout.LIST_Y + VftLayout.LIST_H / 2 - 4;
        switch (sync.state()) {
            case NONE, LOADING -> graphics.drawCenteredString(this.font, "加载中…", centerX, centerY, TEXT_DARK);
            case FAILED -> {
                List<FormattedCharSequence> lines = this.font.split(Component.literal("交易列表同步失败，请重新打开交易界面"), VftLayout.LIST_W - 8);
                int y = centerY - (lines.size() - 1) * 5;
                for (FormattedCharSequence line : lines) {
                    graphics.drawCenteredString(this.font, line, centerX, y, TEXT_RED);
                    y += 10;
                }
            }
            case READY -> {
                List<TradeEntry> filtered = sync.filteredEntries();
                if (filtered.isEmpty()) {
                    String message = sync.query().trim().isEmpty() ? "没有可显示的可用交易" : "没有符合条件的交易";
                    graphics.drawCenteredString(this.font, message, centerX, centerY, TEXT_DARK);
                } else {
                    int startIndex = sync.scrollRow() * VftLayout.COLS;
                    int selectedTradeId = sync.selectedTradeId();
                    for (int row = 0; row < VftLayout.ROWS; row++) {
                        for (int col = 0; col < VftLayout.COLS; col++) {
                            int index = startIndex + row * VftLayout.COLS + col;
                            if (index >= filtered.size()) {
                                continue;
                            }
                            TradeEntry entry = filtered.get(index);
                            int cx = VftLayout.LIST_X + col * VftLayout.CELL;
                            int cy = VftLayout.LIST_Y + row * VftLayout.CELL;
                            boolean hovered = !sync.dialogOpen()
                                    && localMouseX >= cx - 1 && localMouseX < cx + 17
                                    && localMouseY >= cy - 1 && localMouseY < cy + 17;
                            this.renderListCell(graphics, cx, cy, entry, entry.tradeId() == selectedTradeId, hovered);
                        }
                    }
                    this.renderScrollbar(graphics);
                }
            }
            default -> {
            }
        }
    }

    private void renderListCell(GuiGraphics graphics, int cx, int cy, TradeEntry entry, boolean selected, boolean hovered) {
        if (hovered) {
            // 与物品槽一致的悬停高亮
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_HIGHLIGHT_BACK, cx - 4, cy - 4, 24, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, cx - 1, cy - 1, 18, 18);
        }
        boolean available = entry.unlocked() && !entry.soldOut();
        if (available) {
            graphics.fill(cx, cy, cx + 16, cy + 16, AVAILABLE_TINT);
        }
        if (selected) {
            graphics.fill(cx, cy, cx + 16, cy + 16, 0x33FFD24D);
        }
        ItemStack output = entry.output();
        if (!output.isEmpty()) {
            graphics.renderItem(output, cx, cy, cx * 31 + cy);
            graphics.renderItemDecorations(this.font, output, cx, cy);
        }
        if (entry.soldOut()) {
            graphics.fill(cx, cy, cx + 16, cy + 16, SOLD_OUT_MASK);
        } else if (!entry.unlocked()) {
            graphics.fill(cx, cy, cx + 16, cy + 16, LOCK_MASK);
        }
        if (hovered) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_HIGHLIGHT_FRONT, cx - 4, cy - 4, 24, 24);
        }
        if (selected) {
            graphics.renderOutline(cx - 2, cy - 2, 20, 20, SELECTED_OUTER);
            graphics.renderOutline(cx - 1, cy - 1, 18, 18, SELECTED_INNER);
        }
    }

    private void renderScrollbar(GuiGraphics graphics) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int x = VftLayout.SCROLL_X;
        int y = VftLayout.SCROLL_Y;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER_TRACK_SPRITE, x + 1, y, 6, VftLayout.SCROLL_H);
        int max = sync.maxScrollRow();
        if (max <= 0) {
            return;
        }
        int thumbH = this.scrollbarThumbHeight();
        int thumbY = y + (int) Math.round((VftLayout.SCROLL_H - thumbH) * (sync.scrollRow() / (double) max));
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER_SPRITE, x + 1, thumbY, 6, thumbH);
    }

    private void renderTradeSlots(GuiGraphics graphics, int localMouseX, int localMouseY) {
        for (Slot slot : this.menu.slots) {
            int sx = slot.x;
            int sy = slot.y;
            boolean hovered = localMouseX >= sx - 1 && localMouseX < sx + 17 && localMouseY >= sy - 1 && localMouseY < sy + 17;
            if (hovered) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_HIGHLIGHT_BACK, sx - 4, sy - 4, 24, 24);
            }
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, sx - 1, sy - 1, 18, 18);
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, sx, sy, sx + sy * this.imageWidth);
                graphics.renderItemDecorations(this.font, stack, sx, sy);
            }
            if (hovered) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_HIGHLIGHT_FRONT, sx - 4, sy - 4, 24, 24);
            }
        }
    }

    private void renderRightPanel(GuiGraphics graphics) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int centerX = VftLayout.RIGHT_PANEL_X + VftLayout.RIGHT_PANEL_W / 2;
        graphics.drawCenteredString(this.font, "支付", (VftLayout.PAY1_X + VftLayout.PAY2_X + 16) / 2, VftLayout.SLOT_TITLE_Y, TEXT_DARK);
        graphics.drawCenteredString(this.font, "获得", VftLayout.RESULT_X + 8, VftLayout.SLOT_TITLE_Y, TEXT_DARK);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARROW_SPRITE, VftLayout.ARROW_X, VftLayout.ARROW_Y, 10, 9);
        if (sync.progressKnown()) {
            graphics.drawCenteredString(this.font, this.progressText(), centerX, VftLayout.PROGRESS_TEXT_Y, TEXT_DARK);
            this.renderXpBar(graphics, sync, centerX);
        }
        TradeEntry selected = sync.selectedEntry();
        String liveStatus = "";
        if (selected != null) {
            graphics.drawCenteredString(this.font, this.xpText(selected), centerX, VftLayout.XP_TEXT_Y, TEXT_DARK);
            if (selected.unlocked() && !selected.soldOut() && sync.state() == ClientTradeSync.State.READY) {
                int check = classifyClient(
                        selected,
                        this.menu.vftTradeContainer().getItem(0),
                        this.menu.vftTradeContainer().getItem(1)
                );
                liveStatus = check == 1 ? "支付物不足" : (check == 2 ? "支付槽物品与当前交易不符" : "");
            }
        }
        String error = this.freshFeedback();
        if (error == null && !liveStatus.isEmpty()) {
            error = liveStatus;
        }
        this.renderPrompt(graphics, this.freshPurchaseNotice(), error);
    }

    private void renderXpBar(GuiGraphics graphics, ClientTradeSync sync, int centerX) {
        if (sync.progressWandering()) {
            return;
        }
        int x = centerX - XP_BAR_W / 2;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, XP_BAR_BG_SPRITE, x, XP_BAR_Y, XP_BAR_W, XP_BAR_H);
        int span = sync.progressXpSpan();
        int filled = span <= 0
                ? XP_BAR_W
                : Mth.clamp((int) Math.round((double) sync.progressXp() * XP_BAR_W / span), 0, XP_BAR_W);
        if (filled > 0) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, XP_BAR_CURRENT_SPRITE, XP_BAR_W, XP_BAR_H, 0, 0, x, XP_BAR_Y, filled, XP_BAR_H);
        }
    }

    private @Nullable String freshFeedback() {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        String message = sync.feedback();
        if (!message.isEmpty() && System.currentTimeMillis() - sync.feedbackAtMs() <= 8000L) {
            return message;
        }
        return null;
    }

    private @Nullable String freshPurchaseNotice() {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        String message = sync.purchaseNotice();
        if (!message.isEmpty() && System.currentTimeMillis() - sync.purchaseNoticeAtMs() <= 8000L) {
            return message;
        }
        return null;
    }

    private String progressText() {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.progressWandering()) {
            return "流浪商人";
        }
        int level = sync.progressLevel();
        int span = sync.progressXpSpan();
        if (span <= 0) {
            return "等级 " + level + "（已满级）";
        }
        return "等级 " + level + "  经验 " + sync.progressXp() + "/" + span;
    }

    private void renderPrompt(GuiGraphics graphics, @Nullable String notice, @Nullable String error) {
        List<FormattedCharSequence> redLines = error == null
                ? List.of()
                : this.font.split(Component.literal(error), VftLayout.PROMPT_W);
        int redCount = Math.min(redLines.size(), 3);
        List<FormattedCharSequence> greenLines = notice == null
                ? List.of()
                : this.font.split(Component.literal(notice), VftLayout.PROMPT_W);
        int greenCount = Math.min(greenLines.size(), 3 - redCount);
        int count = greenCount + redCount;
        if (count <= 0) {
            return;
        }
        int textHeight = count * 8 + Math.max(0, count - 1);
        int y = VftLayout.PROMPT_Y + Math.max(0, (VftLayout.PROMPT_H - textHeight) / 2);
        int centerX = VftLayout.RIGHT_PANEL_X + VftLayout.RIGHT_PANEL_W / 2;
        for (int i = 0; i < greenCount; i++) {
            graphics.drawCenteredString(this.font, greenLines.get(i), centerX, y, TEXT_GREEN);
            y += 9;
        }
        for (int i = 0; i < redCount; i++) {
            graphics.drawCenteredString(this.font, redLines.get(i), centerX, y, TEXT_RED);
            y += 9;
        }
    }

    private int dialogX() {
        return (VftLayout.IMAGE_WIDTH - DIALOG_W) / 2;
    }

    private int dialogY() {
        return (VftLayout.IMAGE_HEIGHT - DIALOG_H) / 2;
    }

    private void renderDialog(GuiGraphics graphics, int mouseX, int mouseY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        int dx = this.leftPos + this.dialogX();
        int dy = this.topPos + this.dialogY();
        graphics.fill(0, 0, this.width, this.height, 0x90000000);
        drawPanel(graphics, dx, dy, DIALOG_W, DIALOG_H);
        graphics.drawCenteredString(this.font, Component.literal("解锁交易"), dx + DIALOG_W / 2, dy + 8, TEXT_DARK);
        int cost = sync.unlockDialogCost();
        graphics.drawCenteredString(this.font, Component.literal("支付 " + cost + " 级经验解锁该商品？"), dx + DIALOG_W / 2, dy + 26, TEXT_DARK);
        int level = this.minecraft.player == null ? 0 : this.minecraft.player.experienceLevel;
        int after = Math.max(0, level - cost);
        graphics.drawCenteredString(this.font, Component.literal("当前 " + level + " 级 → 支付后 " + after + " 级"), dx + DIALOG_W / 2, dy + 38, TEXT_GRAY);
        boolean waiting = sync.unlockDialogWaiting();
        int confirmX = dx + 20;
        int cancelX = dx + 116;
        int buttonY = dy + 62;
        boolean hoverConfirm = !waiting && mouseX >= confirmX && mouseX < confirmX + 84 && mouseY >= buttonY && mouseY < buttonY + 18;
        boolean hoverCancel = !waiting && mouseX >= cancelX && mouseX < cancelX + 84 && mouseY >= buttonY && mouseY < buttonY + 18;
        drawDialogButton(graphics, confirmX, buttonY, 84, 18, waiting ? "请稍候…" : "确认支付", waiting, hoverConfirm);
        drawDialogButton(graphics, cancelX, buttonY, 84, 18, "取消", waiting, hoverCancel);
    }

    private void drawDialogButton(GuiGraphics graphics, int x, int y, int w, int h, String label, boolean disabled, boolean hovered) {
        Identifier sprite = disabled ? BUTTON_DISABLED_SPRITE : (hovered ? BUTTON_HIGHLIGHTED_SPRITE : BUTTON_SPRITE);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, w, h);
        int color = disabled ? 0xFFA0A0A0 : 0xFFFFFFFF;
        graphics.drawCenteredString(this.font, label, x + w / 2, y + (h - 8) / 2, color);
    }

    private void queueTooltips(GuiGraphics graphics, int mouseX, int mouseY, int localX, int localY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        TradeEntry entry = null;
        if (sync.state() == ClientTradeSync.State.READY) {
            entry = this.listEntryAt(localX, localY);
        }
        if (entry != null) {
            graphics.setComponentTooltipForNextFrame(this.font, this.buildListTooltip(entry), mouseX, mouseY);
            return;
        }
        for (Slot slot : this.menu.slots) {
            if (slot.hasItem() && this.isOverSlot(slot, mouseX, mouseY)) {
                ItemStack stack = slot.getItem();
                graphics.setTooltipForNextFrame(this.font, stack, mouseX, mouseY);
                return;
            }
        }
    }

    private @Nullable TradeEntry listEntryAt(double localX, double localY) {
        ClientTradeSync sync = ClientTradeSync.INSTANCE;
        if (sync.state() != ClientTradeSync.State.READY) {
            return null;
        }
        if (localX < VftLayout.LIST_X || localX >= VftLayout.LIST_X + VftLayout.LIST_W
                || localY < VftLayout.LIST_Y || localY >= VftLayout.LIST_Y + VftLayout.LIST_H) {
            return null;
        }
        int col = (int) ((localX - VftLayout.LIST_X) / VftLayout.CELL);
        int row = (int) ((localY - VftLayout.LIST_Y) / VftLayout.CELL);
        if (col < 0 || col >= VftLayout.COLS || row < 0 || row >= VftLayout.ROWS) {
            return null;
        }
        int index = (sync.scrollRow() + row) * VftLayout.COLS + col;
        List<TradeEntry> filtered = sync.filteredEntries();
        if (index < 0 || index >= filtered.size()) {
            return null;
        }
        return filtered.get(index);
    }

    private List<Component> buildListTooltip(TradeEntry entry) {
        List<Component> lines = new ArrayList<>();
        lines.add(entry.output().getHoverName().copy().withStyle(ChatFormatting.WHITE));
        if (entry.requiredLevel() > 0) {
            lines.add(Component.literal("等级：" + entry.requiredLevel()).withStyle(ChatFormatting.GRAY));
        }
        try {
            List<Component> vanilla = entry.output().getTooltipLines(Item.TooltipContext.of(this.minecraft.level), this.minecraft.player, TooltipFlag.NORMAL);
            for (int i = 1; i < vanilla.size(); i++) {
                lines.add(vanilla.get(i));
            }
        } catch (RuntimeException ignored) {
            // Keep the base tooltip even if the client tooltip lookup fails.
        }
        if (!entry.unlocked()) {
            lines.add(Component.literal("未解锁：需支付 " + entry.unlockCostLevels() + " 级经验").withStyle(ChatFormatting.RED));
        }
        String cost = costText(entry.costA());
        if (!entry.costB().isEmpty()) {
            cost += " + " + costText(entry.costB());
        }
        if (!cost.isEmpty()) {
            lines.add(Component.literal("支付：" + cost).withStyle(ChatFormatting.YELLOW));
        }
        lines.add(Component.literal(this.xpText(entry)).withStyle(ChatFormatting.GREEN));
        if (entry.soldOut()) {
            lines.add(Component.literal("已售罄").withStyle(ChatFormatting.DARK_RED));
        }
        return lines;
    }

    private static String costText(ItemStack stack) {
        if (stack.isEmpty()) {
            return "";
        }
        return stack.getHoverName().getString() + " ×" + stack.getCount();
    }

    private String xpText(TradeEntry entry) {
        boolean wandering = false;
        if (this.minecraft.level != null) {
            Entity entity = this.minecraft.level.getEntity(this.entityId);
            wandering = entity instanceof WanderingTrader;
        }
        return (wandering ? "商人经验 +" : "村民经验 +") + entry.xp();
    }

    // 0 = valid, 1 = insufficient, 2 = mismatch
    private static int classifyClient(TradeEntry entry, ItemStack s0, ItemStack s1) {
        ItemStack costA = entry.costA();
        ItemStack costB = entry.costB();
        boolean s0Empty = s0.isEmpty();
        boolean s1Empty = s1.isEmpty();
        boolean a0 = !s0Empty && matchesCost(s0, costA);
        boolean a1 = !s1Empty && matchesCost(s1, costA);
        if (costB.isEmpty()) {
            boolean ok0 = a0 && s0.getCount() >= costA.getCount();
            boolean ok1 = a1 && s1.getCount() >= costA.getCount();
            if ((ok0 && s1Empty) || (ok1 && s0Empty)) {
                return 0;
            }
            if ((!s0Empty && !a0) || (!s1Empty && !a1)) {
                return 2;
            }
            if (!s0Empty && !s1Empty) {
                return 2;
            }
            return 1;
        }
        boolean b0 = !s0Empty && matchesCost(s0, costB);
        boolean b1 = !s1Empty && matchesCost(s1, costB);
        boolean enoughA0 = a0 && s0.getCount() >= costA.getCount();
        boolean enoughA1 = a1 && s1.getCount() >= costA.getCount();
        boolean enoughB0 = b0 && s0.getCount() >= costB.getCount();
        boolean enoughB1 = b1 && s1.getCount() >= costB.getCount();
        if ((enoughA0 && enoughB1) || (enoughB0 && enoughA1)) {
            return 0;
        }
        if ((!s0Empty && !a0 && !b0) || (!s1Empty && !a1 && !b1)) {
            return 2;
        }
        if (s0Empty || s1Empty) {
            return 1;
        }
        if (!(a0 && b1) && !(b0 && a1)) {
            return 2;
        }
        return 1;
    }

    private static boolean matchesCost(ItemStack slot, ItemStack cost) {
        if (slot.isEmpty() || cost.isEmpty() || !slot.is(cost.getItem())) {
            return false;
        }
        try {
            DataComponentPatch.SplitResult split = cost.getComponentsPatch().split();
            for (TypedDataComponent<?> component : split.added()) {
                if (!componentMatches(slot, component)) {
                    return false;
                }
            }
            for (DataComponentType<?> removed : split.removed()) {
                if (slot.get(removed) != null) {
                    return false;
                }
            }
            return true;
        } catch (RuntimeException e) {
            return ItemStack.isSameItemSameComponents(slot, cost);
        }
    }

    private static <T> boolean componentMatches(ItemStack slot, TypedDataComponent<T> component) {
        return Objects.equals(slot.get(component.type()), component.value());
    }

    private static final class PurchaseButton extends AbstractButton {
        private final Runnable callback;

        private PurchaseButton(int x, int y, int width, int height, Component message, Runnable callback) {
            super(x, y, width, height, message);
            this.callback = callback;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (this.active) {
                this.callback.run();
            }
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float a) {
            this.renderDefaultSprite(graphics);
            this.renderDefaultLabel(graphics.textRendererForWidget(this, GuiGraphics.HoveredTextEffects.NONE));
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return wrapDefaultNarrationMessage(this.getMessage());
        }

        @Override
        public void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }
}
