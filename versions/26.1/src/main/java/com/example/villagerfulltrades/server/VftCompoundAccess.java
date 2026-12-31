package com.example.villagerfulltrades.server;

import net.minecraft.world.Container;

/** Duck interface implemented by the CompoundContainer mixin (double chest halves). */
public interface VftCompoundAccess {
    Container vftFirstContainer();

    Container vftSecondContainer();
}
