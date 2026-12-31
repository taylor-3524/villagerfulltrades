package com.example.villagerfulltrades.client;

import com.example.villagerfulltrades.VftLayout;
import com.example.villagerfulltrades.net.PurchaseNoticePayload;
import com.example.villagerfulltrades.net.SyncTradesChunkPayload;
import com.example.villagerfulltrades.net.SyncTradesHeaderPayload;
import com.example.villagerfulltrades.net.SyncVillagerProgressPayload;
import com.example.villagerfulltrades.net.TradeEntry;
import com.example.villagerfulltrades.net.TradeSelectionPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jspecify.annotations.Nullable;

/**
 * Client-side chunked sync state machine and session UI state (selection, search, scroll, dialog, feedback).
 */
public final class ClientTradeSync {
    public static final ClientTradeSync INSTANCE = new ClientTradeSync();
    private static final long SYNC_TIMEOUT_MS = 5000L;

    public enum State {
        NONE,
        LOADING,
        READY,
        FAILED
    }

    /** Client-side quick filter chips in the trade list header. */
    public enum Filter {
        ALL("全部交易"),
        AVAILABLE("可购买"),
        LOCKED("待解锁"),
        SOLD_OUT("已售罄");

        private final String label;

        Filter(String label) {
            this.label = label;
        }

        public String label() {
            return this.label;
        }
    }

    private State state = State.NONE;
    private int entityId = -1;
    private int syncId = -1;
    private boolean legacy;
    private int currentLevel = 1;
    private boolean progressKnown;
    private boolean progressWandering;
    private int progressLevel = 1;
    private int progressXp;
    private int progressXpSpan;
    private int totalCount;
    private int totalChunks;
    private int receivedChunks;
    private final Map<Integer, List<TradeEntry>> chunkMap = new HashMap<>();
    private List<TradeEntry> entries = List.of();
    private final Map<Integer, String> searchCache = new HashMap<>();
    private @Nullable List<TradeEntry> filteredCache;
    private long deadlineMs;

    private int selectedTradeId = -1;
    private int pendingUnlockTradeId = -1;
    private String query = "";
    private Filter filter = Filter.ALL;
    private int scrollRow;
    private String feedback = "";
    private long feedbackAtMs;
    private String purchaseNotice = "";
    private long purchaseNoticeAtMs;

    private int unlockDialogTradeId = -1;
    private int unlockDialogCost;
    private boolean unlockDialogWaiting;

    private ClientTradeSync() {
    }

    public void beginSession(int entityId) {
        this.state = State.NONE;
        this.entityId = entityId;
        this.syncId = -1;
        this.legacy = false;
        this.currentLevel = 1;
        this.progressKnown = false;
        this.progressWandering = false;
        this.progressLevel = 1;
        this.progressXp = 0;
        this.progressXpSpan = 0;
        this.totalCount = 0;
        this.totalChunks = 0;
        this.receivedChunks = 0;
        this.chunkMap.clear();
        this.entries = List.of();
        this.searchCache.clear();
        this.filteredCache = null;
        this.deadlineMs = 0L;
        this.selectedTradeId = -1;
        this.pendingUnlockTradeId = -1;
        this.query = "";
        this.filter = Filter.ALL;
        this.scrollRow = 0;
        this.feedback = "";
        this.feedbackAtMs = 0L;
        this.purchaseNotice = "";
        this.purchaseNoticeAtMs = 0L;
        this.unlockDialogTradeId = -1;
        this.unlockDialogCost = 0;
        this.unlockDialogWaiting = false;
    }

    public void reset() {
        this.beginSession(-1);
    }

    public State state() {
        return this.state;
    }

    public int entityId() {
        return this.entityId;
    }

    public boolean legacy() {
        return this.legacy;
    }

    public int currentLevel() {
        return this.currentLevel;
    }

    public boolean progressKnown() {
        return this.progressKnown;
    }

    public boolean progressWandering() {
        return this.progressWandering;
    }

    public int progressLevel() {
        return this.progressLevel;
    }

    public int progressXp() {
        return this.progressXp;
    }

    public int progressXpSpan() {
        return this.progressXpSpan;
    }

    public List<TradeEntry> entries() {
        return this.entries;
    }

    public int selectedTradeId() {
        return this.selectedTradeId;
    }

    public @Nullable TradeEntry selectedEntry() {
        return findEntry(this.selectedTradeId);
    }

    public @Nullable TradeEntry findEntry(int tradeId) {
        if (tradeId == -1) {
            return null;
        }
        for (TradeEntry entry : this.entries) {
            if (entry.tradeId() == tradeId) {
                return entry;
            }
        }
        return null;
    }

    public @Nullable TradeEntry entryById(int tradeId) {
        return findEntry(tradeId);
    }

    public String query() {
        return this.query;
    }

    public void setQuery(String query) {
        this.query = query == null ? "" : query;
        this.scrollRow = 0;
        this.filteredCache = null;
    }

    public Filter filter() {
        return this.filter;
    }

    public void setFilter(Filter filter) {
        this.filter = filter == null ? Filter.ALL : filter;
        this.scrollRow = 0;
        this.filteredCache = null;
    }

    /** Number of entries matching a given filter, ignoring the text query (used by chip tooltips). */
    public int countForFilter(Filter filter) {
        int count = 0;
        for (TradeEntry entry : this.entries) {
            if (matchesFilter(entry, filter)) {
                count++;
            }
        }
        return count;
    }

    private static boolean matchesFilter(TradeEntry entry, Filter filter) {
        switch (filter) {
            case AVAILABLE:
                return entry.unlocked() && !entry.soldOut();
            case LOCKED:
                return !entry.unlocked() && !entry.soldOut();
            case SOLD_OUT:
                return entry.soldOut();
            case ALL:
            default:
                return true;
        }
    }

    public int scrollRow() {
        return this.scrollRow;
    }

    public void setScrollRow(int row) {
        int max = maxScrollRow();
        this.scrollRow = Math.max(0, Math.min(row, max));
    }

    public int maxScrollRow() {
        int count = this.filteredEntries().size();
        int rows = (count + VftLayout.COLS - 1) / VftLayout.COLS;
        return Math.max(0, rows - VftLayout.ROWS);
    }

    public List<TradeEntry> filteredEntries() {
        if (this.filteredCache == null) {
            this.filteredCache = computeFiltered();
        }
        return this.filteredCache;
    }

    private List<TradeEntry> computeFiltered() {
        String trimmed = this.query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
        if (tokens.length == 0 && this.filter == Filter.ALL) {
            return this.entries;
        }
        List<TradeEntry> out = new ArrayList<>();
        for (TradeEntry entry : this.entries) {
            if (!matchesFilter(entry, this.filter)) {
                continue;
            }
            boolean match = true;
            if (tokens.length > 0) {
                String text = searchText(entry);
                for (String token : tokens) {
                    if (!text.contains(token)) {
                        match = false;
                        break;
                    }
                }
            }
            if (match) {
                out.add(entry);
            }
        }
        return out;
    }

    private String searchText(TradeEntry entry) {
        String cached = this.searchCache.get(entry.tradeId());
        if (cached == null) {
            cached = buildSearchText(entry.output());
            this.searchCache.put(entry.tradeId(), cached);
        }
        return cached;
    }

    private static String buildSearchText(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        StringBuilder sb = new StringBuilder();
        sb.append(stack.getHoverName().getString());
        try {
            List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL);
            for (Component line : lines) {
                sb.append('\n').append(line.getString());
            }
        } catch (RuntimeException ignored) {
            // Fall back to the hover name only.
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------
    // Feedback / dialog
    // ------------------------------------------------------------------

    public String feedback() {
        return this.feedback;
    }

    public long feedbackAtMs() {
        return this.feedbackAtMs;
    }

    public String purchaseNotice() {
        return this.purchaseNotice;
    }

    public long purchaseNoticeAtMs() {
        return this.purchaseNoticeAtMs;
    }

    public void showFeedback(String message) {
        this.feedback = message == null ? "" : message;
        this.feedbackAtMs = System.currentTimeMillis();
        if (this.unlockDialogWaiting) {
            this.unlockDialogTradeId = -1;
            this.unlockDialogWaiting = false;
            this.pendingUnlockTradeId = -1;
        }
    }

    public void onPurchaseNotice(PurchaseNoticePayload notice) {
        if (notice.entityId() != this.entityId || this.entityId == -1) {
            return;
        }
        String name = notice.item().isEmpty() ? "物品" : notice.item().getHoverName().getString();
        String message = name + "已自动放入背包";
        if (notice.total() > 1) {
            message += " x" + notice.total();
        }
        this.purchaseNotice = message;
        this.purchaseNoticeAtMs = System.currentTimeMillis();
        // A successful purchase supersedes stale error prompts.
        this.feedback = "";
        this.feedbackAtMs = 0L;
    }

    public int unlockDialogTradeId() {
        return this.unlockDialogTradeId;
    }

    public int unlockDialogCost() {
        return this.unlockDialogCost;
    }

    public boolean unlockDialogWaiting() {
        return this.unlockDialogWaiting;
    }

    public boolean dialogOpen() {
        return this.unlockDialogTradeId != -1;
    }

    public void openUnlockDialog(int tradeId, int cost) {
        if (this.unlockDialogWaiting) {
            return;
        }
        this.unlockDialogTradeId = tradeId;
        this.unlockDialogCost = cost;
        this.unlockDialogWaiting = false;
    }

    public void markUnlockWaiting() {
        this.unlockDialogWaiting = true;
        this.pendingUnlockTradeId = this.unlockDialogTradeId;
    }

    public void closeUnlockDialog() {
        this.unlockDialogTradeId = -1;
        this.unlockDialogCost = 0;
        this.unlockDialogWaiting = false;
        this.pendingUnlockTradeId = -1;
    }

    public void cancelUnlockDialog() {
        if (this.unlockDialogWaiting) {
            return;
        }
        this.unlockDialogTradeId = -1;
        this.unlockDialogCost = 0;
        this.pendingUnlockTradeId = -1;
    }

    // ------------------------------------------------------------------
    // Network events
    // ------------------------------------------------------------------

    public void onHeader(SyncTradesHeaderPayload header) {
        if (header.entityId() != this.entityId || this.entityId == -1) {
            return;
        }
        this.state = State.LOADING;
        this.syncId = header.syncId();
        this.legacy = header.legacy();
        this.currentLevel = header.currentLevel();
        this.totalCount = header.totalCount();
        this.totalChunks = header.totalChunks();
        this.receivedChunks = 0;
        this.chunkMap.clear();
        this.entries = List.of();
        this.filteredCache = null;
        this.deadlineMs = System.currentTimeMillis() + SYNC_TIMEOUT_MS;
        if (this.totalChunks <= 0) {
            finishReady();
        }
    }

    public void onChunk(SyncTradesChunkPayload chunk) {
        if (this.state != State.LOADING) {
            return;
        }
        if (chunk.entityId() != this.entityId || chunk.syncId() != this.syncId) {
            return;
        }
        int index = chunk.chunkIndex();
        if (index < 0 || index >= this.totalChunks || this.chunkMap.containsKey(index)) {
            return;
        }
        this.chunkMap.put(index, chunk.entries());
        this.receivedChunks++;
        if (this.receivedChunks >= this.totalChunks) {
            finishReady();
        }
    }

    private void finishReady() {
        List<TradeEntry> all = new ArrayList<>(this.totalCount);
        for (int i = 0; i < this.totalChunks; i++) {
            List<TradeEntry> chunk = this.chunkMap.get(i);
            if (chunk != null) {
                all.addAll(chunk);
            }
        }
        this.entries = all;
        this.filteredCache = null;
        this.state = State.READY;
        this.deadlineMs = 0L;

        if (this.pendingUnlockTradeId != -1) {
            TradeEntry pending = findEntry(this.pendingUnlockTradeId);
            if (pending != null && pending.unlocked()) {
                this.selectedTradeId = pending.tradeId();
                this.unlockDialogTradeId = -1;
                this.unlockDialogCost = 0;
                this.unlockDialogWaiting = false;
                this.pendingUnlockTradeId = -1;
            } else if (pending == null) {
                this.pendingUnlockTradeId = -1;
                this.unlockDialogTradeId = -1;
                this.unlockDialogWaiting = false;
            }
        }
        if (this.selectedTradeId != -1 && findEntry(this.selectedTradeId) == null) {
            this.selectedTradeId = -1;
        }
        this.scrollRow = Math.max(0, Math.min(this.scrollRow, maxScrollRow()));
    }

    public void onProgress(SyncVillagerProgressPayload progress) {
        if (progress.entityId() != this.entityId || this.entityId == -1) {
            return;
        }
        this.progressKnown = true;
        this.progressWandering = progress.wandering();
        this.progressLevel = progress.level();
        this.progressXp = progress.xp();
        this.progressXpSpan = progress.xpSpan();
    }

    public void onSelection(TradeSelectionPayload selection) {
        if (selection.entityId() != this.entityId || this.entityId == -1) {
            return;
        }
        int tradeId = selection.tradeId();
        this.selectedTradeId = tradeId == -1 ? -1 : (findEntry(tradeId) != null ? tradeId : -1);
        if (this.unlockDialogWaiting && this.unlockDialogTradeId == tradeId && tradeId != -1) {
            this.unlockDialogTradeId = -1;
            this.unlockDialogCost = 0;
            this.unlockDialogWaiting = false;
            this.pendingUnlockTradeId = -1;
        }
        this.ensureSelectedVisible();
    }

    /** Scrolls the list so the selected trade stays visible after the unlocked-first reordering. */
    private void ensureSelectedVisible() {
        if (this.selectedTradeId == -1) {
            return;
        }
        List<TradeEntry> filtered = this.filteredEntries();
        for (int i = 0; i < filtered.size(); i++) {
            if (filtered.get(i).tradeId() == this.selectedTradeId) {
                int row = i / VftLayout.COLS;
                if (row < this.scrollRow) {
                    this.setScrollRow(row);
                } else if (row >= this.scrollRow + VftLayout.ROWS) {
                    this.setScrollRow(row - VftLayout.ROWS + 1);
                }
                return;
            }
        }
    }

    public void onFeedback(String message) {
        showFeedback(message);
    }

    public void tick() {
        if (this.state == State.LOADING && this.deadlineMs > 0L && System.currentTimeMillis() > this.deadlineMs) {
            this.state = State.FAILED;
            this.chunkMap.clear();
            this.entries = List.of();
            this.filteredCache = null;
            this.receivedChunks = 0;
            this.deadlineMs = 0L;
        }
    }
}
