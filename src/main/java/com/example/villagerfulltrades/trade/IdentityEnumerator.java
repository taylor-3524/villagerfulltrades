package com.example.villagerfulltrades.trade;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

/**
 * Extensible enumerator for one kind of identity-determining item modifier.
 * New random identity sources only need a new implementation registered in {@link IdentityEnumerators};
 * no profession-specific logic changes are required.
 */
public interface IdentityEnumerator {
    /** Whether this enumerator handles the given modifier function. */
    boolean supports(LootItemFunction function);

    /** Enumerates every reachable identity outcome of the function. */
    List<PinChoice> enumerate(EnumerationContext context, LootItemFunction function);

    /** True when the function is a no-op (one fixed outcome) if it offers no choices. */
    default boolean isNoOpWhenEmpty(LootItemFunction function) {
        return false;
    }

    record PinChoice(IdentityPin pin, String key) {
    }

    record EnumerationContext(ServerLevel level, ItemStack preStack, LootContext lootContext) {
    }
}
