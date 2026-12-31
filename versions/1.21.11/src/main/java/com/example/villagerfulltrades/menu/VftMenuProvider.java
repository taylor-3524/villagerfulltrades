package com.example.villagerfulltrades.menu;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

public final class VftMenuProvider implements ExtendedScreenHandlerFactory<Integer> {
    private final AbstractVillager villager;

    public VftMenuProvider(AbstractVillager villager) {
        this.villager = villager;
    }

    @Override
    public Component getDisplayName() {
        return this.villager.getDisplayName();
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new CustomMerchantMenu(containerId, inventory, this.villager);
    }

    @Override
    public Integer getScreenOpeningData(ServerPlayer player) {
        return this.villager.getId();
    }
}
