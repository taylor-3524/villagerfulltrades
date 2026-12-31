package com.example.villagerfulltrades;

import com.example.villagerfulltrades.net.VftNetworking;
import com.example.villagerfulltrades.net.VftRegistry;
import com.example.villagerfulltrades.trade.FullTradeManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VillagerFullTrades implements ModInitializer {
    public static final String MOD_ID = "villagerfulltrades";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        VftRegistry.init();
        VftNetworking.init();
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof AbstractVillager villager) {
                FullTradeManager.onEntityLoad(villager, world);
            }
        });
        LOGGER.info("Villager Full Trades initialized");
    }
}
