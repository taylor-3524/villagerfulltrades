package com.example.villagerfulltrades.server;

import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;

/**
 * Per-player list of storage containers (chests, barrels, shulker boxes) the player has opened.
 * Stored in open order; iteration for payment walks it newest-first.
 */
public final class VftOpenedContainers {
    public static final class Ref {
        public final String dimension;
        public final BlockPos pos;

        public Ref(String dimension, BlockPos pos) {
            this.dimension = dimension;
            this.pos = pos;
        }

        String key() {
            return this.dimension + "|" + this.pos.getX() + "|" + this.pos.getY() + "|" + this.pos.getZ();
        }
    }

    final LinkedHashMap<String, Ref> refs = new LinkedHashMap<>();

    public void add(String dimension, BlockPos pos) {
        Ref ref = new Ref(dimension, pos);
        String key = ref.key();
        this.refs.remove(key);
        this.refs.put(key, ref);
        while (this.refs.size() > OpenedContainerTracker.MAX_TRACKED_CONTAINERS) {
            String oldest = this.refs.keySet().iterator().next();
            this.refs.remove(oldest);
        }
    }

    public void clear() {
        this.refs.clear();
    }

    public void copyFrom(VftOpenedContainers other) {
        this.refs.clear();
        this.refs.putAll(other.refs);
    }

    public int size() {
        return this.refs.size();
    }
}
