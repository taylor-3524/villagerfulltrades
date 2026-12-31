package com.example.villagerfulltrades;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.common.MinecraftForge;

@Mod(modid = "villagerfulltrades", name = "Villager Full Trades", version = "1.6.0")
public class VillagerFullTrades {
    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new FullTradeHandler());
    }
}
