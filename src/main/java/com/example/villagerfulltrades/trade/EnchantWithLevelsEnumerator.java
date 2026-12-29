package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantWithLevelsFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

/**
 * enchant_with_levels: enumerates each enchantment type once with the highest level reachable inside the
 * trade's level range (no type x level cartesian product).
 */
public final class EnchantWithLevelsEnumerator implements IdentityEnumerator {
    @Override
    public boolean supports(LootItemFunction function) {
        return function instanceof EnchantWithLevelsFunction;
    }

    @Override
    public List<PinChoice> enumerate(EnumerationContext context, LootItemFunction function) {
        EnchantWithLevelsFunction fn = (EnchantWithLevelsFunction) function;
        ItemStack pre = context.preStack();
        Enchantable enchantable = pre.get(DataComponents.ENCHANTABLE);
        if (enchantable == null) {
            return List.of();
        }
        int bonus = enchantable.value() / 4;
        List<Integer> baseCosts = ProviderValues.possibleInts(fn.levels, context.lootContext());
        if (baseCosts.isEmpty()) {
            baseCosts = List.of(0);
        }
        boolean isBook = pre.is(Items.BOOK);
        LinkedHashMap<String, PinChoice> out = new LinkedHashMap<>();
        for (Holder<Enchantment> holder : EnumeratorSupport.enchantmentPool(context.level(), fn.options)) {
            Enchantment enchantment = holder.value();
            if (!enchantment.isPrimaryItem(pre) && !isBook) {
                continue;
            }
            int best = -1;
            for (int lvl = enchantment.getMaxLevel(); lvl >= enchantment.getMinLevel(); lvl--) {
                int minCost = enchantment.getMinCost(lvl);
                int maxCost = enchantment.getMaxCost(lvl);
                boolean reachable = false;
                for (int base : baseCosts) {
                    int lowCost1 = base + 1;
                    int highCost1 = base + 1 + 2 * bonus;
                    int finalLow = (int) Math.round(lowCost1 * 0.85) - 1;
                    int finalHigh = (int) Math.round(highCost1 * 1.15) + 1;
                    if (minCost <= finalHigh && maxCost >= finalLow) {
                        reachable = true;
                        break;
                    }
                }
                if (reachable) {
                    best = lvl;
                    break;
                }
            }
            if (best > 0) {
                String key = "enchant_levels/" + EnumeratorSupport.idOf(holder) + "@" + best;
                out.putIfAbsent(key, new PinChoice(new IdentityPin.EnchantPin(holder, best), key));
            }
        }
        return new ArrayList<>(out.values());
    }
}
