package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import org.jspecify.annotations.Nullable;

/**
 * Registry of {@link IdentityEnumerator}s keyed by modifier function type.
 */
public final class IdentityEnumerators {
    private static final List<IdentityEnumerator> ENUMERATORS = new ArrayList<>();

    static {
        register(new EnchantRandomlyEnumerator());
        register(new EnchantWithLevelsEnumerator());
        register(new SetRandomPotionEnumerator());
        register(new SetRandomDyesEnumerator());
        register(new SetStewEffectEnumerator());
    }

    private IdentityEnumerators() {
    }

    public static void register(IdentityEnumerator enumerator) {
        ENUMERATORS.add(enumerator);
    }

    public static @Nullable IdentityEnumerator find(LootItemFunction function) {
        for (IdentityEnumerator enumerator : ENUMERATORS) {
            if (enumerator.supports(function)) {
                return enumerator;
            }
        }
        return null;
    }
}
