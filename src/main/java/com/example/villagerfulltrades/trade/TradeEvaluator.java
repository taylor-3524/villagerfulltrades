package com.example.villagerfulltrades.trade;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import net.minecraft.world.level.storage.loot.functions.EnchantWithLevelsFunction;
import net.minecraft.world.level.storage.loot.functions.FilteredFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SequenceFunction;
import net.minecraft.world.level.storage.loot.functions.SetRandomDyesFunction;
import net.minecraft.world.level.storage.loot.functions.SetRandomPotionFunction;
import net.minecraft.world.level.storage.loot.functions.SetStewEffectFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * Evaluates a VillagerTrade (or a pinned variant of it) into a MerchantOffer, mirroring
 * VillagerTrade#getOffer while replacing identity-determining modifiers with their pinned result.
 */
public final class TradeEvaluator {
    private TradeEvaluator() {
    }

    public static LootContext createContext(ServerLevel level, AbstractVillager entity, RandomSource random) {
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, entity.position())
                .withParameter(LootContextParams.THIS_ENTITY, entity)
                .withParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED, Unit.INSTANCE)
                .create(LootContextParamSets.VILLAGER_TRADE);
        return new LootContext.Builder(params).withOptionalRandomSource(random).create(Optional.empty());
    }

    public static LootContext createContext(ServerLevel level, AbstractVillager entity) {
        return createContext(level, entity, RandomSource.create());
    }

    public static @Nullable MerchantOffer evaluate(ExpandedTradeTemplate template, LootContext ctx) {
        return evaluate(template.trade, template.pins, ctx);
    }

    public static @Nullable MerchantOffer evaluate(VillagerTrade trade, Map<LootItemFunction, IdentityPin> pins, LootContext ctx) {
        if (trade.merchantPredicate.isPresent() && !trade.merchantPredicate.get().value().test(ctx)) {
            return null;
        }
        ItemStack result = trade.gives.create();
        if (trade.givenItemModifier.isPresent()) {
            result = applyModifierChain(trade.givenItemModifier.get(), result, ctx, pins);
            if (result.isEmpty()) {
                return null;
            }
        }
        int additionalCost = 0;
        Integer additionalTradeCost = result.remove(DataComponents.ADDITIONAL_TRADE_COST);
        if (additionalTradeCost != null) {
            additionalCost += additionalTradeCost;
        }
        if (trade.doubleTradePriceEnchantments.isPresent()) {
            HolderSet<Enchantment> enchantments = trade.doubleTradePriceEnchantments.get();
            ItemEnchantments stored = result.get(DataComponents.STORED_ENCHANTMENTS);
            if (stored != null && stored.keySet().stream().anyMatch(enchantments::contains)) {
                additionalCost *= 2;
            }
        }
        ItemCost itemCost = trade.wants.toItemCost(ctx, additionalCost);
        if (itemCost.count() < 1) {
            return null;
        }
        Optional<ItemCost> additionalItemCost = trade.additionalWants.map(cost -> cost.toItemCost(ctx, 0));
        if (additionalItemCost.isPresent() && additionalItemCost.get().count() < 1) {
            return null;
        }
        return new MerchantOffer(
                itemCost,
                additionalItemCost,
                result,
                Math.max(trade.maxUses.value().getInt(ctx), 1),
                Math.max(trade.xp.value().getInt(ctx), 0),
                Math.max(trade.reputationDiscount.value().getFloat(ctx), 0.0F)
        );
    }

    public static ItemStack applyModifierChain(
            Holder<LootItemFunction> holder,
            ItemStack stack,
            LootContext ctx,
            Map<LootItemFunction, IdentityPin> pins
    ) {
        if (stack.isEmpty()) {
            return stack;
        }
        LootItemFunction fn = holder.value();
        if (fn instanceof SequenceFunction sequence) {
            if (conditionFails(sequence, ctx)) {
                return stack;
            }
            for (Holder<LootItemFunction> inner : sequence.functions) {
                stack = applyModifierChain(inner, stack, ctx, pins);
                if (stack.isEmpty()) {
                    break;
                }
            }
            return stack;
        }
        if (fn instanceof FilteredFunction filtered) {
            if (conditionFails(filtered, ctx)) {
                return stack;
            }
            Optional<Holder<LootItemFunction>> next = filtered.filter.test(stack) ? filtered.onPass : filtered.onFail;
            return next.isPresent() ? applyModifierChain(next.get(), stack, ctx, pins) : stack;
        }
        IdentityPin pin = pins.get(fn);
        if (pin != null) {
            if (fn instanceof EnchantRandomlyFunction random) {
                if (conditionFails(random, ctx)) {
                    return stack;
                }
                if (pin instanceof IdentityPin.EnchantPin enchantPin) {
                    ItemStack out = stack;
                    if (out.is(Items.BOOK)) {
                        out = new ItemStack(Items.ENCHANTED_BOOK);
                    }
                    out.enchant(enchantPin.enchantment(), enchantPin.level());
                    if (random.includeAdditionalCostComponent && ctx.hasParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED)) {
                        out.set(DataComponents.ADDITIONAL_TRADE_COST, 2 + ctx.getRandom().nextInt(5 + enchantPin.level() * 10) + 3 * enchantPin.level());
                    }
                    return out;
                }
            } else if (fn instanceof EnchantWithLevelsFunction withLevels) {
                if (conditionFails(withLevels, ctx)) {
                    return stack;
                }
                if (pin instanceof IdentityPin.EnchantPin enchantPin) {
                    int enchantmentCost = withLevels.levels.value().getInt(ctx);
                    ItemStack out = stack;
                    if (out.is(Items.BOOK)) {
                        out = new ItemStack(Items.ENCHANTED_BOOK);
                    }
                    out.enchant(enchantPin.enchantment(), enchantPin.level());
                    if (withLevels.includeAdditionalCostComponent
                            && ctx.hasParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED)
                            && !out.isEmpty()
                            && enchantmentCost > 0) {
                        out.set(DataComponents.ADDITIONAL_TRADE_COST, enchantmentCost);
                    }
                    return out;
                }
            } else if (fn instanceof SetRandomPotionFunction) {
                if (conditionFails((LootItemConditionalFunction) fn, ctx)) {
                    return stack;
                }
                if (pin instanceof IdentityPin.PotionPin potionPin) {
                    stack.update(DataComponents.POTION_CONTENTS, PotionContents.EMPTY, potionPin.potion(), PotionContents::withPotion);
                    return stack;
                }
            } else if (fn instanceof SetRandomDyesFunction) {
                if (conditionFails((LootItemConditionalFunction) fn, ctx)) {
                    return stack;
                }
                if (pin instanceof IdentityPin.DyePin dyePin) {
                    return DyedItemColor.applyDyes(stack, dyePin.dyes());
                }
            } else if (fn instanceof SetStewEffectFunction stew) {
                if (conditionFails(stew, ctx)) {
                    return stack;
                }
                if (pin instanceof IdentityPin.StewPin stewPin) {
                    if (stack.is(Items.SUSPICIOUS_STEW) && !stew.effects.isEmpty()) {
                        SetStewEffectFunction.EffectEntry entry = stew.effects.get(stewPin.effectIndex());
                        Holder<MobEffect> effect = entry.effect();
                        int duration = entry.duration().value().getInt(ctx);
                        if (!effect.value().isInstantaneous()) {
                            duration *= 20;
                        }
                        SuspiciousStewEffects.Entry newEntry = new SuspiciousStewEffects.Entry(effect, duration);
                        stack.update(DataComponents.SUSPICIOUS_STEW_EFFECTS, SuspiciousStewEffects.EMPTY, newEntry, SuspiciousStewEffects::withEffectAdded);
                    }
                    return stack;
                }
            }
        }
        return fn.apply(stack, ctx);
    }

    public static boolean conditionFails(LootItemConditionalFunction fn, LootContext ctx) {
        return !fn.condition.isEmpty() && !fn.condition.get().value().test(ctx);
    }
}
