package com.example.villagerfulltrades.trade;

/**
 * Persistent state of one expanded trade of a FULL entity (keyed by tradeId).
 */
public final class OfferState {
    public int uses;
    public int maxUses;
    public int demand;
    public int specialPriceDiff;

    public OfferState(int uses, int maxUses, int demand, int specialPriceDiff) {
        this.uses = uses;
        this.maxUses = Math.max(1, maxUses);
        this.demand = demand;
        this.specialPriceDiff = specialPriceDiff;
    }
}
