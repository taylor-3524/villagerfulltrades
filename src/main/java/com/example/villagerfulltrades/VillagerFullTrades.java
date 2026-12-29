package com.example.villagerfulltrades;

import com.example.villagerfulltrades.net.VftNetworking;
import com.example.villagerfulltrades.net.VftRegistry;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VillagerFullTrades implements ModInitializer {
    public static final String MOD_ID = "villagerfulltrades";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        VftRegistry.init();
        VftNetworking.init();
        LOGGER.info("Villager Full Trades initialized");
    }
}
