package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.trade.FullTradeManager;
import com.example.villagerfulltrades.trade.VftVillagerInvoker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerMixin implements VftVillagerInvoker {
    @Unique
    private @Nullable VillagerProfession vft$previousProfession;

    @Invoker("updateTrades")
    public abstract void vftInvokeUpdateTrades(ServerLevel level);

    @Inject(method = "updateTrades", at = @At("HEAD"), cancellable = true)
    private void vft$updateTrades(ServerLevel level, CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        if (FullTradeManager.handleUpdateTrades(self, level)) {
            ci.cancel();
        }
    }

    @Inject(method = "restock", at = @At("TAIL"))
    private void vft$afterRestock(CallbackInfo ci) {
        FullTradeManager.absorbStates((Villager) (Object) this);
    }

    @Inject(method = "setVillagerData", at = @At("HEAD"))
    private void vft$beforeSetVillagerData(VillagerData data, CallbackInfo ci) {
        this.vft$previousProfession = ((Villager) (Object) this).getVillagerData().profession().value();
    }

    @Inject(method = "setVillagerData", at = @At("TAIL"))
    private void vft$afterSetVillagerData(VillagerData data, CallbackInfo ci) {
        VillagerProfession previous = this.vft$previousProfession;
        this.vft$previousProfession = null;
        if (previous != null && previous != data.profession().value()) {
            FullTradeManager.onProfessionChanged((Villager) (Object) this);
        }
    }
}
