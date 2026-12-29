package com.example.villagerfulltrades.trade;

import com.example.villagerfulltrades.VillagerFullTrades;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.DiscardItem;
import net.minecraft.world.level.storage.loot.functions.ExplorationMapFunction;
import net.minecraft.world.level.storage.loot.functions.FilteredFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SequenceFunction;
import org.jspecify.annotations.Nullable;

/**
 * Generic variant enumerator: walks a VillagerTrade's modifier chain, finds identity-determining
 * modifiers through the extensible {@link IdentityEnumerators} registry, and builds the cartesian
 * product of all reachable identity outcomes. World-state random modifiers are kept untouched.
 */
public final class VariantEnumerator {
    private static final int MAX_DEPTH = 32;

    private VariantEnumerator() {
    }

    public record Variant(String key, Map<LootItemFunction, IdentityPin> pins) {
    }

    public record Result(List<Variant> variants, boolean worldStateRandom) {
    }

    private record IdentitySource(LootItemFunction function, List<IdentityEnumerator.PinChoice> choices) {
    }

    public static Result enumerate(
            AbstractVillager entity,
            ServerLevel level,
            VillagerTrade trade,
            @Nullable ResourceKey<VillagerTrade> tradeKey,
            @Nullable ResourceKey<TradeSet> tradeSetKey
    ) {
        boolean[] worldState = {false};
        List<IdentitySource> sources = new ArrayList<>();
        Optional<Holder<LootItemFunction>> modifier = trade.givenItemModifier;
        if (modifier.isPresent()) {
            LootContext simCtx = TradeEvaluator.createContext(level, entity);
            ItemStack initial = trade.gives.create();
            collect(entity, level, tradeKey, tradeSetKey, modifier.get(), initial, simCtx, sources, worldState, 0);
        }
        if (sources.isEmpty()) {
            return new Result(List.of(new Variant("fixed", new IdentityHashMap<>())), worldState[0]);
        }
        List<Variant> variants = new ArrayList<>();
        buildVariants(0, sources, new IdentityHashMap<>(), new ArrayList<>(), variants);
        return new Result(variants, worldState[0]);
    }

    private static void collect(
            AbstractVillager entity,
            ServerLevel level,
            @Nullable ResourceKey<VillagerTrade> tradeKey,
            @Nullable ResourceKey<TradeSet> tradeSetKey,
            Holder<LootItemFunction> holder,
            ItemStack current,
            LootContext simCtx,
            List<IdentitySource> sources,
            boolean[] worldState,
            int depth
    ) {
        if (depth > MAX_DEPTH) {
            return;
        }
        LootItemFunction fn = holder.value();
        if (fn instanceof SequenceFunction sequence) {
            ItemStack cur = current;
            for (Holder<LootItemFunction> inner : sequence.functions) {
                collect(entity, level, tradeKey, tradeSetKey, inner, cur.copy(), simCtx, sources, worldState, depth + 1);
                cur = simulateApply(inner, cur, simCtx);
                if (cur.isEmpty()) {
                    break;
                }
            }
            return;
        }
        if (fn instanceof FilteredFunction filtered) {
            if (filtered.onPass.isPresent()) {
                collect(entity, level, tradeKey, tradeSetKey, filtered.onPass.get(), current.copy(), simCtx, sources, worldState, depth + 1);
            }
            if (filtered.onFail.isPresent() && !(filtered.onFail.get().value() instanceof DiscardItem)) {
                collect(entity, level, tradeKey, tradeSetKey, filtered.onFail.get(), current.copy(), simCtx, sources, worldState, depth + 1);
            }
            return;
        }
        if (fn instanceof ExplorationMapFunction) {
            // World-state dependent random: keep vanilla randomness, never log as unrecognized.
            worldState[0] = true;
            return;
        }
        IdentityEnumerator enumerator = IdentityEnumerators.find(fn);
        if (enumerator != null) {
            IdentityEnumerator.EnumerationContext context = new IdentityEnumerator.EnumerationContext(level, current, simCtx);
            List<IdentityEnumerator.PinChoice> choices = enumerator.enumerate(context, fn);
            if (choices.isEmpty() && enumerator.isNoOpWhenEmpty(fn)) {
                return;
            }
            sources.add(new IdentitySource(fn, choices));
            return;
        }
        logIfUnrecognized(entity, tradeKey, tradeSetKey, fn);
    }

    private static ItemStack simulateApply(Holder<LootItemFunction> holder, ItemStack stack, LootContext ctx) {
        try {
            if (holder.value() instanceof ExplorationMapFunction) {
                return stack;
            }
            return holder.value().apply(stack.copy(), ctx);
        } catch (RuntimeException e) {
            return stack;
        }
    }

    private static void buildVariants(
            int index,
            List<IdentitySource> sources,
            IdentityHashMap<LootItemFunction, IdentityPin> pins,
            List<String> keys,
            List<Variant> out
    ) {
        if (index >= sources.size()) {
            out.add(new Variant(String.join("|", keys), new IdentityHashMap<>(pins)));
            return;
        }
        IdentitySource source = sources.get(index);
        for (IdentityEnumerator.PinChoice choice : source.choices) {
            pins.put(source.function, choice.pin());
            keys.add(choice.key());
            buildVariants(index + 1, sources, pins, keys, out);
            keys.removeLast();
            pins.remove(source.function);
        }
    }

    private static void logIfUnrecognized(
            AbstractVillager entity,
            @Nullable ResourceKey<VillagerTrade> tradeKey,
            @Nullable ResourceKey<TradeSet> tradeSetKey,
            LootItemFunction fn
    ) {
        Identifier typeId = BuiltInRegistries.LOOT_FUNCTION_TYPE.getKey(fn.codec());
        if (typeId != null && "minecraft".equals(typeId.getNamespace())) {
            return;
        }
        Identifier entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String entityType = entityTypeId != null ? entityTypeId.toString() : "unknown";
        String merchant;
        if (entity instanceof Villager villager) {
            merchant = BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().profession().value()).toString();
        } else {
            merchant = "wandering_trader";
        }
        String setKey = tradeSetKey != null ? tradeSetKey.identifier().toString() : "unknown";
        String tradeKeyStr = tradeKey != null ? tradeKey.identifier().toString() : "inline";
        String modifierId = typeId != null ? typeId.toString() : String.valueOf(fn.codec());
        VillagerFullTrades.LOGGER.warn(
                "无法识别的随机模板：entity={}, merchant={}, tradeSet={}, trade={}, modifier={}, reason={}，保留原版随机",
                entityType, merchant, setKey, tradeKeyStr, modifierId, "未注册的修饰器枚举器"
        );
    }
}
