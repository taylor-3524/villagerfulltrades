package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.trade.FullTradeManager;
import com.example.villagerfulltrades.trade.VftVillagerAccess;
import com.example.villagerfulltrades.trade.VillagerVftData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractVillager.class)
public abstract class AbstractVillagerMixin implements VftVillagerAccess {
    @Shadow
    protected @Nullable MerchantOffers offers;

    @Unique
    private VillagerVftData vft$data;

    @Override
    public VillagerVftData vftData() {
        if (this.vft$data == null) {
            this.vft$data = new VillagerVftData();
        }
        return this.vft$data;
    }

    @Override
    public MerchantOffers vftGetOffersRaw() {
        return this.offers;
    }

    @Override
    public void vftSetOffersRaw(MerchantOffers offers) {
        this.offers = offers;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void vft$onSave(CompoundTag output, CallbackInfo ci) {
        FullTradeManager.onSave((AbstractVillager) (Object) this, output);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void vft$onLoad(CompoundTag input, CallbackInfo ci) {
        FullTradeManager.onLoaded((AbstractVillager) (Object) this, input);
    }
}
