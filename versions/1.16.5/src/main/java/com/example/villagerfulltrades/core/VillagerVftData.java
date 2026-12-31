package com.example.villagerfulltrades.core;

import java.util.List;
import net.minecraft.world.item.trading.MerchantOffer;

/** Per-entity state attached through the AbstractVillager mixin. */
public final class VillagerVftData {
    public static final int MODE_UNMARKED = 0;
    public static final int MODE_FULL = 1;
    public static final int MODE_LEGACY = 2;

    public int mode = MODE_UNMARKED;
    public boolean loadedFromDisk;
    public boolean initialized;
    public int builtLevel;

    /** Transient sampled pool for this entity (null until built for a FULL entity). */
    public transient List<FullTradeCore.PoolOffer> pool;

    public void reset() {
        this.pool = null;
        this.initialized = false;
        this.builtLevel = 0;
    }
}
