package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.server.VftTradeService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "sendMerchantOffers", at = @At("HEAD"), cancellable = true)
    private void vft$sendMerchantOffers(
            int containerId,
            MerchantOffers offers,
            int merchantLevel,
            int merchantXp,
            boolean showProgressBar,
            boolean canRestock,
            CallbackInfo ci
    ) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (self.containerMenu instanceof CustomMerchantMenu menu) {
            ci.cancel();
            VftTradeService.onVanillaOfferRefresh(self, menu);
        }
    }
}
