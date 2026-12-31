package com.example.villagerfulltrades.trade;

import net.minecraft.server.level.ServerLevel;

/**
 * Duck interface implemented by the Villager mixin to invoke protected {@code updateTrades(ServerLevel)}.
 */
public interface VftVillagerInvoker {
    void vftInvokeUpdateTrades(ServerLevel level);
}
