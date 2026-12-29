package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetRandomPotionFunction;

/**
 * set_random_potion: enumerates every potion in options (or all potions when options is absent).
 */
public final class SetRandomPotionEnumerator implements IdentityEnumerator {
    @Override
    public boolean supports(LootItemFunction function) {
        return function instanceof SetRandomPotionFunction;
    }

    @Override
    public List<PinChoice> enumerate(EnumerationContext context, LootItemFunction function) {
        SetRandomPotionFunction fn = (SetRandomPotionFunction) function;
        Iterable<Holder<Potion>> pool;
        if (fn.options.isPresent()) {
            pool = fn.options.get();
        } else {
            pool = context.level().registryAccess().lookupOrThrow(Registries.POTION).listElements()
                    .map(holder -> (Holder<Potion>) holder)
                    .toList();
        }
        LinkedHashMap<String, PinChoice> out = new LinkedHashMap<>();
        for (Holder<Potion> holder : pool) {
            String key = "potion/" + EnumeratorSupport.idOf(holder);
            out.putIfAbsent(key, new PinChoice(new IdentityPin.PotionPin(holder), key));
        }
        return new ArrayList<>(out.values());
    }

    @Override
    public boolean isNoOpWhenEmpty(LootItemFunction function) {
        SetRandomPotionFunction potion = (SetRandomPotionFunction) function;
        return potion.options.isPresent() && !potion.options.get().iterator().hasNext();
    }
}
