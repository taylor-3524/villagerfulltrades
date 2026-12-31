package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.core.VftLoadContext;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @Inject(method = "create(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;", at = @At("HEAD"))
    private static void vft$enterCreate(CompoundTag input, Level level, EntitySpawnReason reason, CallbackInfoReturnable<Optional<Entity>> cir) {
        VftLoadContext.enter(reason == EntitySpawnReason.LOAD);
    }

    @Inject(method = "create(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;", at = @At("RETURN"))
    private static void vft$exitCreate(CompoundTag input, Level level, EntitySpawnReason reason, CallbackInfoReturnable<Optional<Entity>> cir) {
        VftLoadContext.exit();
    }
}
