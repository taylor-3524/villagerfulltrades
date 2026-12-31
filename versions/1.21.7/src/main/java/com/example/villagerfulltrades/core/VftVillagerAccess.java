package com.example.villagerfulltrades.core;

import net.minecraft.world.item.trading.MerchantOffers;

public interface VftVillagerAccess {
    VillagerVftData vftData();

    MerchantOffers vftGetOffers();

    void vftSetOffers(MerchantOffers offers);
}
