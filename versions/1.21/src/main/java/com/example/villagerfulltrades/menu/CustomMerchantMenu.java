package com.example.villagerfulltrades.menu;

import com.example.villagerfulltrades.VftLayout;
import com.example.villagerfulltrades.VillagerFullTrades;
import com.example.villagerfulltrades.net.VftRegistry;
import com.example.villagerfulltrades.server.VftTradeService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Custom merchant menu: slot 0/1 payment, slot 2 preview, then player inventory (27 + 9 hotbar).
 * The server instance holds the merchant entity reference; the client instance only knows the entity id.
 */
public class CustomMerchantMenu extends AbstractContainerMenu {
    public static final int PAY_SLOT_0 = 0;
    public static final int PAY_SLOT_1 = 1;
    public static final int PREVIEW_SLOT = 2;
    public static final int INV_START = 3;
    public static final int INV_MAIN_END = 30;
    public static final int INV_END = 39;

    private final SimpleContainer tradeContainer = new SimpleContainer(3) {
        @Override
        public void setChanged() {
            super.setChanged();
            if (!CustomMerchantMenu.this.previewSyncing) {
                CustomMerchantMenu.this.onTradeContainerChanged();
            }
        }
    };
    private final @Nullable AbstractVillager merchant;
    private final int entityId;
    private final @Nullable Player owner;
    private int selectedTradeId = -1;
    private int syncId;
    private boolean previewSyncing;
    /** Result item (count 1) and accumulated count of the most recent consecutive purchases. */
    private @Nullable ItemStack lastPurchaseItem;
    private int lastPurchaseTotal;

    /** Server-side constructor. */
    public CustomMerchantMenu(int containerId, Inventory inventory, AbstractVillager merchant) {
        super(VftRegistry.VFT_MERCHANT_MENU, containerId);
        this.merchant = merchant;
        this.entityId = merchant.getId();
        this.owner = inventory.player;
        this.initSlots(inventory);
    }

    /** Client-side constructor, invoked via ExtendedMenuType. */
    public CustomMerchantMenu(int containerId, Inventory inventory, int entityId) {
        super(VftRegistry.VFT_MERCHANT_MENU, containerId);
        this.merchant = null;
        this.entityId = entityId;
        this.owner = inventory.player;
        this.initSlots(inventory);
    }

    private void initSlots(Inventory inventory) {
        this.addSlot(new Slot(this.tradeContainer, 0, VftLayout.PAY1_X, VftLayout.SLOT_Y));
        this.addSlot(new Slot(this.tradeContainer, 1, VftLayout.PAY2_X, VftLayout.SLOT_Y));
        this.addSlot(new PreviewSlot(this.tradeContainer, 2, VftLayout.RESULT_X, VftLayout.SLOT_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inventory, col + row * 9 + 9, VftLayout.INV_X + col * 18, VftLayout.INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inventory, col, VftLayout.INV_X + col * 18, VftLayout.INV_Y + 58));
        }
    }

    public int vftEntityId() {
        return this.entityId;
    }

    public @Nullable AbstractVillager vftMerchant() {
        return this.merchant;
    }

    public @Nullable ServerPlayer vftServerPlayer() {
        return this.owner instanceof ServerPlayer serverPlayer ? serverPlayer : null;
    }

    public SimpleContainer vftTradeContainer() {
        return this.tradeContainer;
    }

    public int vftSelectedTradeId() {
        return this.selectedTradeId;
    }

    public void vftSetSelectedTradeId(int selectedTradeId) {
        this.selectedTradeId = selectedTradeId;
    }

    public boolean vftPreviewSyncing() {
        return this.previewSyncing;
    }

    public void vftSetPreviewSyncing(boolean previewSyncing) {
        this.previewSyncing = previewSyncing;
    }

    public @Nullable ItemStack vftLastPurchaseItem() {
        return this.lastPurchaseItem;
    }

    public int vftLastPurchaseTotal() {
        return this.lastPurchaseTotal;
    }

    public void vftSetLastPurchase(ItemStack item, int total) {
        this.lastPurchaseItem = item.copyWithCount(1);
        this.lastPurchaseTotal = total;
    }

    private void onTradeContainerChanged() {
        if (this.merchant == null || !(this.owner instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (serverPlayer.containerMenu != this) {
            return;
        }
        VftTradeService.refreshPreviewFromSlots(serverPlayer, this);
    }

    public int vftNextSyncId() {
        return ++this.syncId;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        return false;
    }

    @Override
    public void clicked(int slotIndex, int buttonNum, ClickType containerInput, Player player) {
        if (slotIndex == PREVIEW_SLOT) {
            return;
        }
        super.clicked(slotIndex, buttonNum, containerInput, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(slotIndex);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        if (slotIndex == PREVIEW_SLOT) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (slotIndex == PAY_SLOT_0 || slotIndex == PAY_SLOT_1) {
            if (!this.moveItemStackTo(stack, INV_START, INV_END, false)) {
                return ItemStack.EMPTY;
            }
        } else if (slotIndex >= INV_START && slotIndex < INV_MAIN_END) {
            if (!this.moveItemStackTo(stack, INV_MAIN_END, INV_END, false)) {
                return ItemStack.EMPTY;
            }
        } else if (slotIndex >= INV_MAIN_END && slotIndex < INV_END) {
            if (!this.moveItemStackTo(stack, INV_START, INV_MAIN_END, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.merchant == null) {
            return true;
        }
        return this.merchant.getTradingPlayer() == player;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (this.merchant == null || this.merchant.isClientSide()) {
            return;
        }
        this.merchant.setTradingPlayer(null);
        for (int i = 0; i < 2; i++) {
            ItemStack stack = this.tradeContainer.removeItemNoUpdate(i);
            if (!stack.isEmpty()) {
                if (!player.isAlive() || (player instanceof ServerPlayer serverPlayer && serverPlayer.hasDisconnected())) {
                    player.drop(stack, false);
                } else {
                    player.getInventory().placeItemBackInInventory(stack);
                }
            }
        }
        this.tradeContainer.removeItemNoUpdate(PREVIEW_SLOT);
    }

    public static final class PreviewSlot extends Slot {
        public PreviewSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }
}
