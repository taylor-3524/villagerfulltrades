package com.example.villagerfulltrades.client;

import com.example.villagerfulltrades.net.VftRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screens.MenuScreens;

public class VillagerFullTradesClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MenuScreens.register(VftRegistry.VFT_MERCHANT_MENU, CustomMerchantScreen::new);
        VftClientNetworking.init();
    }
}
