package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.server.VftTradeService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Merchant.class)
public interface MerchantMixin {
    @Inject(method = "openTradingScreen", at = @At("HEAD"), cancellable = true)
    private void vft$openTradingScreen(Player player, Component title, int level, CallbackInfo ci) {
        if ((Object) this instanceof AbstractVillager villager && player instanceof ServerPlayer serverPlayer) {
            ci.cancel();
            VftTradeService.openTradingScreen(serverPlayer, villager, title);
        }
    }
}
