package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.trade.FullTradeManager;
import com.example.villagerfulltrades.trade.VftVillagerInvoker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerMixin implements VftVillagerInvoker {
    @Unique
    private @Nullable VillagerProfession vft$previousProfession;

    @Invoker("updateTrades")
    public abstract void vftInvokeUpdateTrades();

    @Inject(method = "updateTrades", at = @At("HEAD"), cancellable = true)
    private void vft$updateTrades(CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        if (FullTradeManager.handleUpdateTrades(self, (ServerLevel) self.level())) {
            ci.cancel();
        }
    }

    @Inject(method = "restock", at = @At("TAIL"))
    private void vft$afterRestock(CallbackInfo ci) {
        FullTradeManager.absorbStates((Villager) (Object) this);
    }

    @Inject(method = "setVillagerData", at = @At("HEAD"))
    private void vft$beforeSetVillagerData(VillagerData data, CallbackInfo ci) {
        this.vft$previousProfession = ((Villager) (Object) this).getVillagerData().getProfession();
    }

    @Inject(method = "setVillagerData", at = @At("TAIL"))
    private void vft$afterSetVillagerData(VillagerData data, CallbackInfo ci) {
        VillagerProfession previous = this.vft$previousProfession;
        this.vft$previousProfession = null;
        if (previous != null && previous != data.getProfession()) {
            FullTradeManager.onProfessionChanged((Villager) (Object) this);
        }
    }
}
