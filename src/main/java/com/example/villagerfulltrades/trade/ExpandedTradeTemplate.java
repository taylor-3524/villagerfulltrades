package com.example.villagerfulltrades.trade;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

/**
 * One fully expanded trade template of a FULL entity. Numeric values (prices, counts, xp, max uses...)
 * are never stored here: only the fixed identity and the source definition.
 */
public final class ExpandedTradeTemplate {
    public final int tradeId;
    public final int requiredLevel;
    public final int unlockCostLevels;
    public final VillagerTrade trade;
    public final ResourceKey<TradeSet> tradeSetKey;
    public final ResourceKey<VillagerTrade> tradeKey;
    public final String variantKey;
    public final int variantOrdinal;
    public final Map<LootItemFunction, IdentityPin> pins;
    public final boolean worldStateRandom;

    public ExpandedTradeTemplate(
            int tradeId,
            int requiredLevel,
            int unlockCostLevels,
            VillagerTrade trade,
            ResourceKey<TradeSet> tradeSetKey,
            ResourceKey<VillagerTrade> tradeKey,
            String variantKey,
            int variantOrdinal,
            Map<LootItemFunction, IdentityPin> pins,
            boolean worldStateRandom
    ) {
        this.tradeId = tradeId;
        this.requiredLevel = requiredLevel;
        this.unlockCostLevels = unlockCostLevels;
        this.trade = trade;
        this.tradeSetKey = tradeSetKey;
        this.tradeKey = tradeKey;
        this.variantKey = variantKey;
        this.variantOrdinal = variantOrdinal;
        this.pins = pins;
        this.worldStateRandom = worldStateRandom;
    }

    public static Map<LootItemFunction, IdentityPin> emptyPins() {
        return new IdentityHashMap<>();
    }
}
