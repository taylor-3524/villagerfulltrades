package com.example.villagerfulltrades.trade;

/**
 * Duck interface implemented by the MerchantOffer mixin: runtime-only sync data.
 */
public interface VftOfferAccess {
    int vftTradeId();

    void vftSetTradeId(int tradeId);

    int vftRequiredLevel();

    void vftSetRequiredLevel(int requiredLevel);
}
