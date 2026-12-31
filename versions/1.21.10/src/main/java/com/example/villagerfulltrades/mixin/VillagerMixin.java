package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.core.FullTradeCore;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerMixin {
    @Unique
    private @Nullable VillagerProfession vft$previousProfession;

    @Inject(method = "updateTrades", at = @At("HEAD"), cancellable = true)
    private void vft$updateTrades(CallbackInfo ci) {
        if (FullTradeCore.handleUpdateTrades((Villager) (Object) this)) {
            ci.cancel();
        }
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
            FullTradeCore.onProfessionChanged((Villager) (Object) this);
        }
    }
}
