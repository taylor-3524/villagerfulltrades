package com.example.villagerfulltrades;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

@Mod(modid = VillagerFullTrades.MODID, name = "Villager Full Trades", version = "1.7.0", acceptableRemoteVersions = "*")
public class VillagerFullTrades {
    public static final String MODID = "villagerfulltrades";

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new FullTradeHandler());
    }
}
