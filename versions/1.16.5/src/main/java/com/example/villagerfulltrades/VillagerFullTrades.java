package com.example.villagerfulltrades;

import com.example.villagerfulltrades.core.FullTradeCore;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.world.entity.npc.AbstractVillager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VillagerFullTrades implements ModInitializer {
    public static final String MOD_ID = "villagerfulltrades";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof AbstractVillager) {
                FullTradeCore.onEntityLoad((AbstractVillager) entity, world);
            }
        });
        LOGGER.info("Villager Full Trades (1.20.4 core compatibility build) initialized");
    }
}
