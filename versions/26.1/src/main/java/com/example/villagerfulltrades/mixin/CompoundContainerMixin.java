package com.example.villagerfulltrades.mixin;

import com.example.villagerfulltrades.server.VftCompoundAccess;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(CompoundContainer.class)
public abstract class CompoundContainerMixin implements VftCompoundAccess {
    @Shadow
    @Final
    private Container container1;

    @Shadow
    @Final
    private Container container2;

    @Override
    public Container vftFirstContainer() {
        return this.container1;
    }

    @Override
    public Container vftSecondContainer() {
        return this.container2;
    }
}
