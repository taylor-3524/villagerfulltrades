package com.example.villagerfulltrades.trade;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Per-entity mod state attached to every AbstractVillager (Villager / WanderingTrader).
 */
public final class VillagerVftData {
    public static final int MODE_UNMARKED = 0;
    public static final int MODE_FULL = 1;
    public static final int MODE_LEGACY = 2;

    public int mode = MODE_UNMARKED;
    public boolean loadedFromDisk;
    public boolean initialized;
    public boolean batchInProgress;

    /** Full expanded pool, null until built for a FULL entity. Not persisted; rebuilt deterministically. */
    public List<ExpandedTradeTemplate> fullTrades;

    /** Lookup by tradeId for the current full pool (transient). */
    public Map<Integer, ExpandedTradeTemplate> templatesById = new HashMap<>();

    /** Persistent trade states for FULL entities, keyed by tradeId. */
    public Map<Integer, OfferState> states = new LinkedHashMap<>();

    /** Persistent per-player unlock records for FULL villagers: player UUID -> unlocked trade ids. */
    public Map<UUID, Set<Integer>> unlocks = new HashMap<>();

    /** LEGACY trade ids: assigned on demand per loaded entity, never persisted. */
    public IdentityHashMap<MerchantOffer, Integer> legacyTradeIds = new IdentityHashMap<>();
    public int nextLegacyTradeId = 1;

    public boolean isFull() {
        return this.mode == MODE_FULL;
    }

    public boolean isLegacy() {
        return this.mode == MODE_LEGACY;
    }

    public int legacyTradeId(MerchantOffer offer) {
        Integer id = this.legacyTradeIds.get(offer);
        if (id == null) {
            id = this.nextLegacyTradeId++;
            this.legacyTradeIds.put(offer, id);
        }
        return id;
    }

    public Integer peekLegacyTradeId(MerchantOffer offer) {
        return this.legacyTradeIds.get(offer);
    }

    public void resetFullState() {
        this.fullTrades = null;
        this.templatesById.clear();
        this.states.clear();
        this.unlocks.clear();
        this.initialized = false;
    }

    public void clearAll() {
        this.resetFullState();
        this.legacyTradeIds.clear();
    }
}
