package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.server.OpenedContainerTracker;
import com.example.villagerfulltrades.server.VftOpenedContainers;
import com.example.villagerfulltrades.server.VftPlayerContainerAccess;
import com.example.villagerfulltrades.server.VftTradeService;
import java.util.OptionalInt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin implements VftPlayerContainerAccess {
    @Unique
    private VftOpenedContainers vft$openedContainers;

    @Override
    public VftOpenedContainers vftOpenedContainers() {
        if (this.vft$openedContainers == null) {
            this.vft$openedContainers = new VftOpenedContainers();
        }
        return this.vft$openedContainers;
    }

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

    @Inject(method = "openMenu", at = @At("RETURN"))
    private void vft$recordOpenedContainer(MenuProvider provider, CallbackInfoReturnable<OptionalInt> cir) {
        OpenedContainerTracker.recordOpened((ServerPlayer) (Object) this);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void vft$loadOpenedContainers(ValueInput input, CallbackInfo ci) {
        OpenedContainerTracker.load((ServerPlayer) (Object) this, input);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void vft$saveOpenedContainers(ValueOutput output, CallbackInfo ci) {
        OpenedContainerTracker.save((ServerPlayer) (Object) this, output);
    }

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void vft$copyOpenedContainers(ServerPlayer oldPlayer, boolean keepEverything, CallbackInfo ci) {
        OpenedContainerTracker.copy(oldPlayer, (ServerPlayer) (Object) this);
    }
}
