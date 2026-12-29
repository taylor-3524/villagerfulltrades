package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

/**
 * enchant_randomly: enumerates every allowed enchantment (highest level each, respecting only_compatible).
 */
public final class EnchantRandomlyEnumerator implements IdentityEnumerator {
    @Override
    public boolean supports(LootItemFunction function) {
        return function instanceof EnchantRandomlyFunction;
    }

    @Override
    public List<PinChoice> enumerate(EnumerationContext context, LootItemFunction function) {
        EnchantRandomlyFunction fn = (EnchantRandomlyFunction) function;
        ItemStack pre = context.preStack();
        LinkedHashMap<String, PinChoice> out = new LinkedHashMap<>();
        boolean targetIsBook = pre.is(Items.BOOK);
        boolean checkCompatibility = !targetIsBook && fn.onlyCompatible;
        for (Holder<Enchantment> holder : EnumeratorSupport.enchantmentPool(context.level(), fn.options)) {
            Enchantment enchantment = holder.value();
            if (checkCompatibility && !enchantment.canEnchant(pre)) {
                continue;
            }
            int level = enchantment.getMaxLevel();
            String key = "enchant_randomly/" + EnumeratorSupport.idOf(holder) + "@" + level;
            out.putIfAbsent(key, new PinChoice(new IdentityPin.EnchantPin(holder, level), key));
        }
        return new ArrayList<>(out.values());
    }
}
