package com.example.villagerfulltrades.trade;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * One fully expanded trade template of a FULL entity for the pre-data-driven trade versions.
 *
 * <p>On 1.21.11 and older, villager trades are produced by hard-coded {@code VillagerTrades.ItemListing}
 * factories. The pool builder samples every listing and stores one concrete prototype offer per distinct
 * player-visible identity (output item + payment item kinds). Numeric values come from the vanilla
 * factory itself; they are re-used when the visible offer snapshot is rebuilt.</p>
 */
public final class ExpandedTradeTemplate {
    public final int tradeId;
    public final int requiredLevel;
    public final int unlockCostLevels;
    /** Concrete prototype offer sampled from the vanilla listing. */
    public final MerchantOffer prototype;
    public final String variantKey;
    public final Map<Object, Object> pins;

    public ExpandedTradeTemplate(
            int tradeId,
            int requiredLevel,
            int unlockCostLevels,
            MerchantOffer prototype,
            String variantKey
    ) {
        this.tradeId = tradeId;
        this.requiredLevel = requiredLevel;
        this.unlockCostLevels = unlockCostLevels;
        this.prototype = prototype;
        this.variantKey = variantKey;
        this.pins = new IdentityHashMap<>();
    }

    public ExpandedTradeTemplate withIds(int tradeId, int requiredLevel, int unlockCostLevels) {
        return new ExpandedTradeTemplate(tradeId, requiredLevel, unlockCostLevels, this.prototype, this.variantKey);
    }
}
