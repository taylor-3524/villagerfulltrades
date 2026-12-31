package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.trade.FullTradeManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.WanderingTrader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WanderingTrader.class)
public abstract class WanderingTraderMixin {
    @Inject(method = "updateTrades", at = @At("HEAD"), cancellable = true)
    private void vft$updateTrades(CallbackInfo ci) {
        WanderingTrader self = (WanderingTrader) (Object) this;
        if (FullTradeManager.handleUpdateTrades(self, (ServerLevel) self.level())) {
            ci.cancel();
        }
    }
}
