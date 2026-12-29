package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetStewEffectFunction;

/**
 * set_stew_effect: enumerates every suspicous stew effect entry.
 */
public final class SetStewEffectEnumerator implements IdentityEnumerator {
    @Override
    public boolean supports(LootItemFunction function) {
        return function instanceof SetStewEffectFunction;
    }

    @Override
    public List<PinChoice> enumerate(EnumerationContext context, LootItemFunction function) {
        SetStewEffectFunction fn = (SetStewEffectFunction) function;
        List<PinChoice> out = new ArrayList<>();
        List<SetStewEffectFunction.EffectEntry> effects = fn.effects;
        for (int i = 0; i < effects.size(); i++) {
            String key = "stew/" + EnumeratorSupport.idOf(effects.get(i).effect()) + "#" + i;
            out.add(new PinChoice(new IdentityPin.StewPin(i), key));
        }
        return out;
    }

    @Override
    public boolean isNoOpWhenEmpty(LootItemFunction function) {
        return ((SetStewEffectFunction) function).effects.isEmpty();
    }
}
