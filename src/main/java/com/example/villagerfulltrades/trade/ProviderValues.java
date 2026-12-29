package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.providers.number.ints.BinomialDistributionGenerator;
import net.minecraft.world.level.storage.loot.providers.number.ints.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.Sum;
import net.minecraft.world.level.storage.loot.providers.number.ints.UniformGenerator;

/**
 * Derives the set of reachable integer values of a ContextIntProvider (used to enumerate
 * reachable dye-mix outcomes without sampling randomness).
 */
public final class ProviderValues {
    private static final int MAX_SET_SIZE = 64;

    private ProviderValues() {
    }

    public static List<Integer> possibleInts(Holder<ContextIntProvider> provider, LootContext ctx) {
        List<Integer> values = new ArrayList<>(possible(provider, ctx, 0));
        values.sort(Integer::compareTo);
        return values;
    }

    private static Set<Integer> possible(Holder<ContextIntProvider> holder, LootContext ctx, int depth) {
        Set<Integer> out = new LinkedHashSet<>();
        if (depth > 16) {
            return out;
        }
        ContextIntProvider provider = holder.value();
        if (provider instanceof ConstantValue constant) {
            out.add(constant.value());
        } else if (provider instanceof UniformGenerator uniform) {
            List<Integer> mins = new ArrayList<>(possible(uniform.min(), ctx, depth + 1));
            List<Integer> maxs = new ArrayList<>(possible(uniform.max(), ctx, depth + 1));
            if (!mins.isEmpty() && !maxs.isEmpty()) {
                int lo = mins.getFirst();
                int hi = maxs.getLast();
                for (int v = lo; v <= hi && out.size() < MAX_SET_SIZE; v++) {
                    out.add(v);
                }
            }
        } else if (provider instanceof BinomialDistributionGenerator binomial) {
            List<Integer> ns = new ArrayList<>(possible(binomial.n(), ctx, depth + 1));
            float p;
            try {
                p = binomial.p().value().getFloatOrThrow(ctx);
            } catch (ArithmeticException e) {
                p = 0.0F;
            }
            for (int n : ns) {
                if (n < 0 || n > 64) {
                    continue;
                }
                if (p <= 0.0F) {
                    out.add(0);
                } else if (p >= 1.0F) {
                    out.add(n);
                } else {
                    for (int v = 0; v <= n; v++) {
                        out.add(v);
                    }
                }
            }
        } else if (provider instanceof Sum sum) {
            List<Integer> acc = new ArrayList<>();
            acc.add(0);
            for (Holder<ContextIntProvider> input : sum.inputs()) {
                Set<Integer> part = possible(input, ctx, depth + 1);
                List<Integer> next = new ArrayList<>();
                for (int a : acc) {
                    for (int b : part) {
                        next.add(a + b);
                        if (next.size() >= MAX_SET_SIZE) {
                            break;
                        }
                    }
                    if (next.size() >= MAX_SET_SIZE) {
                        break;
                    }
                }
                acc = next;
                if (acc.isEmpty()) {
                    break;
                }
            }
            out.addAll(acc);
        } else {
            // Fallback: sample a few evaluations on the (throwaway) enumeration context.
            for (int i = 0; i < 64; i++) {
                int v = provider.getInt(ctx);
                if (v >= 0 && v <= 16) {
                    out.add(v);
                }
            }
        }
        return out;
    }
}
