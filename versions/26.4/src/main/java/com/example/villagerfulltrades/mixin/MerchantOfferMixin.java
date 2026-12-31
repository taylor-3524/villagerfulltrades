package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.trade.VftOfferAccess;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MerchantOffer.class)
public abstract class MerchantOfferMixin implements VftOfferAccess {
    @Unique
    private int vft$tradeId;
    @Unique
    private int vft$requiredLevel;

    @Override
    public int vftTradeId() {
        return this.vft$tradeId;
    }

    @Override
    public void vftSetTradeId(int tradeId) {
        this.vft$tradeId = tradeId;
    }

    @Override
    public int vftRequiredLevel() {
        return this.vft$requiredLevel;
    }

    @Override
    public void vftSetRequiredLevel(int requiredLevel) {
        this.vft$requiredLevel = requiredLevel;
    }
}
