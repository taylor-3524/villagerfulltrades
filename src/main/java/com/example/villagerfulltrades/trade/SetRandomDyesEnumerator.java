package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetRandomDyesFunction;

/**
 * set_random_dyes: enumerates every reachable final dyed_color, deduplicated by resulting color.
 */
public final class SetRandomDyesEnumerator implements IdentityEnumerator {
    private static final int MAX_ROLLS = 6;

    @Override
    public boolean supports(LootItemFunction function) {
        return function instanceof SetRandomDyesFunction;
    }

    @Override
    public List<PinChoice> enumerate(EnumerationContext context, LootItemFunction function) {
        SetRandomDyesFunction fn = (SetRandomDyesFunction) function;
        List<Integer> rolls = ProviderValues.possibleInts(fn.numberOfDyes, context.lootContext());
        LinkedHashMap<Integer, List<DyeColor>> byRgb = new LinkedHashMap<>();
        List<DyeColor> colors = DyeColor.VALUES;
        for (int roll : rolls) {
            if (roll <= 0) {
                continue;
            }
            int count = Math.min(roll, MAX_ROLLS);
            combineDyes(colors, count, 0, new ArrayList<>(), byRgb);
        }
        List<PinChoice> out = new ArrayList<>(byRgb.size());
        for (var entry : byRgb.entrySet()) {
            int rgb = entry.getKey();
            String key = String.format("dyed/%06X", rgb & 0xFFFFFF);
            out.add(new PinChoice(new IdentityPin.DyePin(rgb, entry.getValue()), key));
        }
        return out;
    }

    private static void combineDyes(List<DyeColor> colors, int remaining, int start, List<DyeColor> chosen, LinkedHashMap<Integer, List<DyeColor>> byRgb) {
        if (remaining == 0) {
            DyedItemColor result = DyedItemColor.applyDyes((DyedItemColor) null, chosen);
            byRgb.putIfAbsent(result.rgb(), List.copyOf(chosen));
            return;
        }
        for (int i = start; i < colors.size(); i++) {
            chosen.add(colors.get(i));
            combineDyes(colors, remaining - 1, i, chosen, byRgb);
            chosen.removeLast();
        }
    }
}
