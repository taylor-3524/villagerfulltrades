package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.trade.VftLoadContext;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Marks entity NBT loads with their spawn reason so only real disk loads (LOAD) count as "from disk".
 * Runtime NBT loading (/summon, structure templates) must not turn freshly spawned entities into LEGACY.
 */
@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @Inject(
            method = "create(Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnRequest;)Ljava/util/Optional;",
            at = @At("HEAD")
    )
    private static void vft$enterCreate(ValueInput input, Level level, EntitySpawnRequest request, CallbackInfoReturnable<Optional<Entity>> cir) {
        VftLoadContext.enter(request.reason() == EntitySpawnReason.LOAD);
    }

    @Inject(
            method = "create(Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnRequest;)Ljava/util/Optional;",
            at = @At("RETURN")
    )
    private static void vft$exitCreate(ValueInput input, Level level, EntitySpawnRequest request, CallbackInfoReturnable<Optional<Entity>> cir) {
        VftLoadContext.exit();
    }

    @Inject(
            method = "create(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;",
            at = @At("HEAD")
    )
    private static void vft$enterCreateTyped(EntityType<?> type, ValueInput input, Level level, EntitySpawnReason reason, CallbackInfoReturnable<Optional<Entity>> cir) {
        VftLoadContext.enter(reason == EntitySpawnReason.LOAD);
    }

    @Inject(
            method = "create(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;",
            at = @At("RETURN")
    )
    private static void vft$exitCreateTyped(EntityType<?> type, ValueInput input, Level level, EntitySpawnReason reason, CallbackInfoReturnable<Optional<Entity>> cir) {
        VftLoadContext.exit();
    }
}
