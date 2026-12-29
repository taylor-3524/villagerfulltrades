package com.example.villagerfulltrades.trade;

/**
 * Tracks whether the entity NBT currently being read comes from an actual disk/chunk load
 * ({@code EntitySpawnReason.LOAD}) rather than a runtime NBT load such as /summon or structure templates.
 * Only disk-loaded unmarked entities are treated as LEGACY; runtime spawned entities stay fresh (FULL).
 */
public final class VftLoadContext {
    private static final ThreadLocal<Boolean> LOADING_FROM_DISK = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Boolean> PREVIOUS = new ThreadLocal<>();

    private VftLoadContext() {
    }

    public static void enter(boolean fromDisk) {
        PREVIOUS.set(LOADING_FROM_DISK.get());
        LOADING_FROM_DISK.set(fromDisk);
    }

    public static void exit() {
        Boolean previous = PREVIOUS.get();
        PREVIOUS.remove();
        if (previous == null) {
            LOADING_FROM_DISK.remove();
        } else {
            LOADING_FROM_DISK.set(previous);
        }
    }

    public static boolean isLoadingFromDisk() {
        return LOADING_FROM_DISK.get();
    }
}
