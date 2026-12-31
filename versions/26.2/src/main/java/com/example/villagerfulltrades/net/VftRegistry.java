package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;

public final class VftRegistry {
    public static final ExtendedMenuType<CustomMerchantMenu, Integer> VFT_MERCHANT_MENU = Registry.register(
            BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "merchant"),
            new ExtendedMenuType<CustomMerchantMenu, Integer>(
                    (containerId, inventory, entityId) -> new CustomMerchantMenu(containerId, inventory, entityId),
                    ByteBufCodecs.VAR_INT
            )
    );

    private VftRegistry() {
    }

    public static void init() {
        // Class loading triggers menu type registration.
    }
}
