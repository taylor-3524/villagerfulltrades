package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.server.VftTradeService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "remove", at = @At("HEAD"))
    private void vft$onRemove(Entity.RemovalReason reason, CallbackInfo ci) {
        if ((Object) this instanceof AbstractVillager villager) {
            VftTradeService.onEntityRemoved(villager);
        }
    }
}
