package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.core.FullTradeCore;
import net.minecraft.world.entity.npc.WanderingTrader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WanderingTrader.class)
public abstract class WanderingTraderMixin {
    @Inject(method = "updateTrades", at = @At("HEAD"), cancellable = true)
    private void vft$updateTrades(CallbackInfo ci) {
        if (FullTradeCore.handleUpdateTrades((WanderingTrader) (Object) this)) {
            ci.cancel();
        }
    }
}
