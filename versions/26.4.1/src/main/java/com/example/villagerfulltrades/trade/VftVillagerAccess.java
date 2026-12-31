package com.example.villagerfulltrades.trade;

import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Duck interface implemented by the AbstractVillager mixin.
 */
public interface VftVillagerAccess {
    VillagerVftData vftData();

    MerchantOffers vftGetOffersRaw();

    void vftSetOffersRaw(MerchantOffers offers);
}
