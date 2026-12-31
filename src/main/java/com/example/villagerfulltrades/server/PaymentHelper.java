package com.example.villagerfulltrades.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Component-sensitive payment slot helpers: classification, filling, returning and inventory space simulation.
 */
public final class PaymentHelper {
    public enum PaymentCheck {
        VALID,
        INSUFFICIENT,
        MISMATCH
    }

    private PaymentHelper() {
    }

    public static PaymentCheck classify(MerchantOffer offer, ItemStack slot0, ItemStack slot1) {
        if (offer.satisfiedBy(slot0, slot1) || offer.satisfiedBy(slot1, slot0)) {
            return PaymentCheck.VALID;
        }
        ItemCost costA = offer.getItemCostA();
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isEmpty()) {
            boolean s0Empty = slot0.isEmpty();
            boolean s1Empty = slot1.isEmpty();
            if ((!s0Empty && !costA.test(slot0)) || (!s1Empty && !costA.test(slot1))) {
                return PaymentCheck.MISMATCH;
            }
            if (!s0Empty && !s1Empty) {
                return PaymentCheck.MISMATCH;
            }
            return PaymentCheck.INSUFFICIENT;
        }
        ItemCost costB = costBOpt.get();
        if (slot0.isEmpty() && slot1.isEmpty()) {
            return PaymentCheck.INSUFFICIENT;
        }
        boolean a0 = !slot0.isEmpty() && costA.test(slot0);
        boolean b0 = !slot0.isEmpty() && costB.test(slot0);
        boolean a1 = !slot1.isEmpty() && costA.test(slot1);
        boolean b1 = !slot1.isEmpty() && costB.test(slot1);
        if ((!slot0.isEmpty() && !a0 && !b0) || (!slot1.isEmpty() && !a1 && !b1)) {
            return PaymentCheck.MISMATCH;
        }
        if (slot0.isEmpty() || slot1.isEmpty()) {
            return PaymentCheck.INSUFFICIENT;
        }
        if (!(a0 && b1) && !(b0 && a1)) {
            return PaymentCheck.MISMATCH;
        }
        return PaymentCheck.INSUFFICIENT;
    }

    /** Combined inventory + payment slots have at least one complete payment set. */
    public static boolean canAffordOneSet(Player player, MerchantOffer offer, SimpleContainer tc) {
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        int needB = costBOpt.map(ItemCost::count).orElse(0);
        int haveA = 0;
        int haveB = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (costA.test(stack)) {
                haveA += stack.getCount();
            }
            if (costBOpt.isPresent() && costBOpt.get().test(stack)) {
                haveB += stack.getCount();
            }
        }
        if (tc != null) {
            for (int i = 0; i < 2; i++) {
                ItemStack stack = tc.getItem(i);
                if (stack.isEmpty()) {
                    continue;
                }
                if (costA.test(stack)) {
                    haveA += stack.getCount();
                }
                if (costBOpt.isPresent() && costBOpt.get().test(stack)) {
                    haveB += stack.getCount();
                }
            }
        }
        if (player instanceof ServerPlayer serverPlayer) {
            for (Container container : OpenedContainerTracker.containersFor(serverPlayer)) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    if (costA.test(stack)) {
                        haveA += stack.getCount();
                    }
                    if (costBOpt.isPresent() && costBOpt.get().test(stack)) {
                        haveB += stack.getCount();
                    }
                }
            }
        }
        return haveA >= needA && (costBOpt.isEmpty() || haveB >= needB);
    }

    /** Standard slot assignment: returns [slotForCostA, slotForCostB or -1]. */
    public static int[] standardSlotAssignment(MerchantOffer offer) {
        ItemCost costA = offer.getItemCostA();
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isEmpty()) {
            return new int[]{0, -1};
        }
        ItemCost costB = costBOpt.get();
        boolean aEmerald = costA.item().value() == Items.EMERALD;
        boolean bEmerald = costB.item().value() == Items.EMERALD;
        if (aEmerald != bEmerald) {
            return aEmerald ? new int[]{1, 0} : new int[]{0, 1};
        }
        return new int[]{0, 1};
    }

    public static int slotCap(ItemCost cost) {
        return Math.min(64, cost.item().value().getDefaultMaxStackSize());
    }

    /** Runs the all-or-nothing return of both payment slots into the player inventory. */
    public static boolean returnSlotsToInventory(Player player, SimpleContainer tc) {
        ItemStack s0 = tc.getItem(0);
        ItemStack s1 = tc.getItem(1);
        if (s0.isEmpty() && s1.isEmpty()) {
            return true;
        }
        List<ItemStack> sim = snapshotInventory(player.getInventory());
        if (!s0.isEmpty() && !simulateAdd(sim, s0)) {
            return false;
        }
        if (!s1.isEmpty() && !simulateAdd(sim, s1)) {
            return false;
        }
        if (!s0.isEmpty()) {
            ItemStack copy = s0.copy();
            addToInventory(player, copy);
        }
        if (!s1.isEmpty()) {
            ItemStack copy = s1.copy();
            addToInventory(player, copy);
        }
        tc.setItem(0, ItemStack.EMPTY);
        tc.setItem(1, ItemStack.EMPTY);
        return true;
    }

    /** Normal click: move exactly one payment set into the standard slots. */
    public static boolean fillSingle(Player player, SimpleContainer tc, MerchantOffer offer) {
        if (!hasEnoughForSet(player, offer, ItemStack.EMPTY, ItemStack.EMPTY)) {
            return false;
        }
        int[] assign = standardSlotAssignment(offer);
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        ItemStack stackA = takeFromInventory(player, costA, ItemStack.EMPTY, needA);
        if (stackA.getCount() < needA) {
            returnToInventory(player, stackA);
            return false;
        }
        tc.setItem(assign[0], stackA);
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent()) {
            int needB = costBOpt.get().count();
            ItemStack stackB = takeFromInventory(player, costBOpt.get(), ItemStack.EMPTY, needB);
            if (stackB.getCount() < needB) {
                returnToInventory(player, stackB);
                return false;
            }
            tc.setItem(assign[1], stackB);
        }
        return true;
    }

    /** Shift click: fill both standard slots with as many sets as possible, up to maxSets sets and each slot's stack limit. */
    public static boolean fillShiftMax(Player player, SimpleContainer tc, MerchantOffer offer, int maxSets) {
        if (!hasEnoughForSet(player, offer, ItemStack.EMPTY, ItemStack.EMPTY)) {
            return false;
        }
        int cappedSets = Math.max(0, maxSets);
        int[] assign = standardSlotAssignment(offer);
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        int capA = Math.min(slotCap(costA), cappedSets * needA);
        ItemStack stackA = takeFromInventory(player, costA, ItemStack.EMPTY, capA);
        stackA.limitSize(Math.min(64, stackA.getMaxStackSize()));
        if (!stackA.isEmpty()) {
            tc.setItem(assign[0], stackA);
        }
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent()) {
            ItemCost costB = costBOpt.get();
            int needB = costB.count();
            int capB = Math.min(slotCap(costB), cappedSets * needB);
            ItemStack stackB = takeFromInventory(player, costB, ItemStack.EMPTY, capB);
            stackB.limitSize(Math.min(64, stackB.getMaxStackSize()));
            if (!stackB.isEmpty()) {
                tc.setItem(assign[1], stackB);
            }
        }
        return setsInSlots(offer, tc.getItem(0), tc.getItem(1)) > 0;
    }

    /**
     * Repeated click on the same trade: takes one more complete payment set from the player inventory
     * and adds it to the slots that currently form a valid payment group.
     */
    public static boolean addOneSet(Player player, SimpleContainer tc, MerchantOffer offer) {
        ItemStack s0 = tc.getItem(0);
        ItemStack s1 = tc.getItem(1);
        int[] layout = currentLayout(offer, s0, s1);
        if (layout == null) {
            return false;
        }
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        if (needA <= 0) {
            return false;
        }
        ItemStack curA = layout[0] == 0 ? s0 : s1;
        if (curA.getCount() + needA > slotCap(costA)) {
            return false;
        }
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        ItemStack curB = ItemStack.EMPTY;
        if (costBOpt.isPresent()) {
            ItemCost costB = costBOpt.get();
            int needB = costB.count();
            if (needB <= 0) {
                return false;
            }
            curB = layout[1] == 0 ? s0 : s1;
            if (curB.getCount() + needB > slotCap(costB)) {
                return false;
            }
        }
        if (!hasEnoughForSet(player, offer, curA, curB)) {
            return false;
        }
        ItemStack addA = takeFromInventory(player, costA, curA, needA);
        if (addA.getCount() < needA) {
            returnToInventory(player, addA);
            return false;
        }
        ItemStack addB = ItemStack.EMPTY;
        if (costBOpt.isPresent()) {
            addB = takeFromInventory(player, costBOpt.get(), curB, costBOpt.get().count());
            if (addB.getCount() < costBOpt.get().count()) {
                returnToInventory(player, addA);
                returnToInventory(player, addB);
                return false;
            }
        }
        mergeIntoSlot(tc, layout[0], curA, addA);
        if (costBOpt.isPresent()) {
            mergeIntoSlot(tc, layout[1], curB, addB);
        }
        return true;
    }

    private static void mergeIntoSlot(SimpleContainer tc, int slot, ItemStack current, ItemStack addition) {
        ItemStack merged = current.isEmpty() ? addition.copy() : current.copy();
        if (!current.isEmpty()) {
            merged.grow(addition.getCount());
        }
        tc.setItem(slot, merged);
    }

    /**
     * Layout of the currently valid payment slots: {slotForCostA, slotForCostB or -1}, or null if invalid.
     */
    private static int[] currentLayout(MerchantOffer offer, ItemStack slot0, ItemStack slot1) {
        ItemCost costA = offer.getItemCostA();
        boolean a0 = !slot0.isEmpty() && costA.test(slot0);
        boolean a1 = !slot1.isEmpty() && costA.test(slot1);
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isEmpty()) {
            if (a0 && slot1.isEmpty()) {
                return new int[]{0, -1};
            }
            if (a1 && slot0.isEmpty()) {
                return new int[]{1, -1};
            }
            return null;
        }
        ItemCost costB = costBOpt.get();
        boolean b0 = !slot0.isEmpty() && costB.test(slot0);
        boolean b1 = !slot1.isEmpty() && costB.test(slot1);
        if (a0 && b1) {
            return new int[]{0, 1};
        }
        if (b0 && a1) {
            return new int[]{1, 0};
        }
        return null;
    }

    /** Number of complete payment sets present in the two payment slots; 0 when they do not form a valid payment group. */
    public static int setsInSlots(MerchantOffer offer, ItemStack slot0, ItemStack slot1) {
        int[] layout = currentLayout(offer, slot0, slot1);
        if (layout == null) {
            return 0;
        }
        int needA = offer.getCostA().getCount();
        if (needA <= 0) {
            return 0;
        }
        int sets = (layout[0] == 0 ? slot0 : slot1).getCount() / needA;
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent()) {
            int needB = costBOpt.get().count();
            if (needB <= 0) {
                return 0;
            }
            sets = Math.min(sets, (layout[1] == 0 ? slot0 : slot1).getCount() / needB);
        }
        return sets;
    }

    /** Max sets whose combined output still fits in a single result stack (1 for unstackable outputs). */
    public static int maxSetsByOutput(MerchantOffer offer) {
        ItemStack result = offer.getResult();
        if (result.isEmpty()) {
            return 0;
        }
        int perSet = Math.max(1, result.getCount());
        return Math.max(1, result.getMaxStackSize() / perSet);
    }

    public static int remainingSets(MerchantOffer offer) {
        return Math.max(0, offer.getMaxUses() - offer.getUses());
    }

    /** Sets displayed in the result preview and executed by "确认购买" for the current payment slots. */
    public static int confirmableSets(MerchantOffer offer, ItemStack slot0, ItemStack slot1) {
        int sets = setsInSlots(offer, slot0, slot1);
        if (sets <= 0) {
            return 0;
        }
        return Math.min(sets, Math.min(maxSetsByOutput(offer), remainingSets(offer)));
    }

    /** Whether one more complete payment set fits in the current payment slot stacks. */
    public static boolean canAddSetToSlots(MerchantOffer offer, ItemStack slot0, ItemStack slot1) {
        int[] layout = currentLayout(offer, slot0, slot1);
        if (layout == null) {
            return false;
        }
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        if (needA <= 0 || (layout[0] == 0 ? slot0 : slot1).getCount() + needA > slotCap(costA)) {
            return false;
        }
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent()) {
            ItemCost costB = costBOpt.get();
            int needB = costB.count();
            if (needB <= 0 || (layout[1] == 0 ? slot0 : slot1).getCount() + needB > slotCap(costB)) {
                return false;
            }
        }
        return true;
    }

    /** Max sets that can be staged at once, bounded by slot stack caps, output stack cap and remaining uses. */
    public static int maxStagedSets(MerchantOffer offer) {
        int cap = Math.min(maxSetsByOutput(offer), remainingSets(offer));
        int needA = offer.getCostA().getCount();
        if (needA <= 0) {
            return 0;
        }
        cap = Math.min(cap, slotCap(offer.getItemCostA()) / needA);
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent()) {
            int needB = costBOpt.get().count();
            if (needB <= 0) {
                return 0;
            }
            cap = Math.min(cap, slotCap(costBOpt.get()) / needB);
        }
        return Math.max(0, cap);
    }

    /** Unconditionally moves both payment slots back to the player inventory (overflow drops at the player). */
    public static void clearSlotsToInventory(Player player, SimpleContainer tc) {
        for (int i = 0; i < 2; i++) {
            ItemStack stack = tc.getItem(i);
            if (!stack.isEmpty()) {
                ItemStack copy = stack.copy();
                tc.setItem(i, ItemStack.EMPTY);
                addToInventory(player, copy);
            }
        }
    }

    /**
     * "持续购买" refill: tops up the payment slots from the player inventory toward targetSets complete sets,
     * keeping the current valid slot layout (or the standard layout when the slots are empty).
     */
    public static void fillToSets(Player player, SimpleContainer tc, MerchantOffer offer, int targetSets) {
        int capped = Math.min(targetSets, maxStagedSets(offer));
        if (capped <= 0) {
            return;
        }
        int[] layout;
        if (tc.getItem(0).isEmpty() && tc.getItem(1).isEmpty()) {
            layout = standardSlotAssignment(offer);
        } else {
            layout = currentLayout(offer, tc.getItem(0), tc.getItem(1));
            if (layout == null) {
                clearSlotsToInventory(player, tc);
                layout = standardSlotAssignment(offer);
            }
        }
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        if (needA > 0) {
            topUpForSets(player, tc, layout[0], costA, needA, capped);
        }
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent() && layout[1] >= 0) {
            ItemCost costB = costBOpt.get();
            int needB = costB.count();
            if (needB > 0) {
                topUpForSets(player, tc, layout[1], costB, needB, capped);
            }
        }
    }

    private static void topUpForSets(Player player, SimpleContainer tc, int slotIndex, ItemCost cost, int need, int targetSets) {
        ItemStack current = tc.getItem(slotIndex);
        int want = Math.min(slotCap(cost), targetSets * need);
        if (current.getCount() >= want) {
            return;
        }
        int missing = want - current.getCount();
        ItemStack taken = takeFromInventory(player, cost, current, missing);
        if (taken.isEmpty()) {
            return;
        }
        ItemStack merged = current.isEmpty() ? taken.copy() : current.copy();
        if (!current.isEmpty()) {
            merged.grow(taken.getCount());
        }
        tc.setItem(slotIndex, merged);
    }

    /**
     * Extracts up to maxAmount matching items from the player inventory (main inventory first, then hotbar).
     * If existing is non-empty the extracted items must share its item+components.
     */
    private static ItemStack takeFromInventory(Player player, ItemCost cost, ItemStack existing, int maxAmount) {
        int remaining = maxAmount;
        ItemStack out = ItemStack.EMPTY;
        Inventory inv = player.getInventory();
        for (int pass = 0; pass < 2 && remaining > 0; pass++) {
            int start = pass == 0 ? 9 : 0;
            int end = pass == 0 ? 36 : 9;
            for (int i = start; i < end && remaining > 0; i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.isEmpty() || !cost.test(stack)) {
                    continue;
                }
                ItemStack template = !existing.isEmpty() ? existing : out;
                if (!template.isEmpty() && !ItemStack.isSameItemSameComponents(template, stack)) {
                    continue;
                }
                int move = Math.min(remaining, stack.getCount());
                if (out.isEmpty()) {
                    out = stack.copyWithCount(move);
                } else {
                    out.grow(move);
                }
                stack.shrink(move);
                remaining -= move;
            }
        }
        if (remaining > 0 && player instanceof ServerPlayer serverPlayer) {
            out = takeFromContainers(serverPlayer, cost, existing, out, remaining);
        }
        return out;
    }

    /**
     * Fallback payment source: extracts matching items from storage containers this player has opened
     * (newest first), skipping unloaded/removed containers. Player inventory is always consumed first.
     */
    private static ItemStack takeFromContainers(ServerPlayer player, ItemCost cost, ItemStack existing, ItemStack out, int remaining) {
        ItemStack result = out;
        for (Container container : OpenedContainerTracker.containersFor(player)) {
            if (remaining <= 0) {
                break;
            }
            int size = container.getContainerSize();
            for (int i = 0; i < size && remaining > 0; i++) {
                ItemStack stack = container.getItem(i);
                if (stack.isEmpty() || !cost.test(stack)) {
                    continue;
                }
                ItemStack template = !existing.isEmpty() ? existing : result;
                if (!template.isEmpty() && !ItemStack.isSameItemSameComponents(template, stack)) {
                    continue;
                }
                int move = Math.min(remaining, stack.getCount());
                ItemStack removed = container.removeItem(i, move);
                if (removed.isEmpty()) {
                    continue;
                }
                if (result.isEmpty()) {
                    result = removed.copy();
                } else {
                    result.grow(removed.getCount());
                }
                container.setChanged();
                remaining -= removed.getCount();
            }
        }
        return result;
    }

    /** True when the player inventory plus opened containers can supply a full extra payment set. */
    private static boolean hasEnoughForSet(Player player, MerchantOffer offer, ItemStack existingA, ItemStack existingB) {
        ItemCost costA = offer.getItemCostA();
        int needA = offer.getCostA().getCount();
        if (needA > 0 && countAvailable(player, costA, existingA) < needA) {
            return false;
        }
        Optional<ItemCost> costBOpt = offer.getItemCostB();
        if (costBOpt.isPresent()) {
            int needB = costBOpt.get().count();
            if (needB > 0 && countAvailable(player, costBOpt.get(), existingB) < needB) {
                return false;
            }
        }
        return true;
    }

    /** Counts usable items for a cost with the same component-consistent template selection as takeFromInventory. */
    private static int countAvailable(Player player, ItemCost cost, ItemStack existing) {
        ItemStack template = existing.isEmpty() ? ItemStack.EMPTY : existing;
        int total = 0;
        Inventory inv = player.getInventory();
        for (int pass = 0; pass < 2; pass++) {
            int start = pass == 0 ? 9 : 0;
            int end = pass == 0 ? 36 : 9;
            for (int i = start; i < end; i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.isEmpty() || !cost.test(stack)) {
                    continue;
                }
                if (template.isEmpty()) {
                    template = stack.copyWithCount(1);
                }
                if (ItemStack.isSameItemSameComponents(template, stack)) {
                    total += stack.getCount();
                }
            }
        }
        if (player instanceof ServerPlayer serverPlayer) {
            for (Container container : OpenedContainerTracker.containersFor(serverPlayer)) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (stack.isEmpty() || !cost.test(stack)) {
                        continue;
                    }
                    if (template.isEmpty()) {
                        template = stack.copyWithCount(1);
                    }
                    if (ItemStack.isSameItemSameComponents(template, stack)) {
                        total += stack.getCount();
                    }
                }
            }
        }
        return total;
    }

    public static boolean consumePayment(MerchantOffer offer, SimpleContainer tc) {
        ItemStack s0 = tc.getItem(0);
        ItemStack s1 = tc.getItem(1);
        if (offer.take(s0, s1)) {
            return true;
        }
        return offer.take(s1, s0);
    }

    public static boolean canAddToInventory(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        List<ItemStack> sim = snapshotInventory(player.getInventory());
        return simulateAdd(sim, stack);
    }

    public static void addToInventory(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack copy = stack.copy();
        player.getInventory().add(copy);
        if (!copy.isEmpty()) {
            player.getInventory().placeItemBackInInventory(copy, Prediction.SERVER_ONLY);
        }
    }

    private static void returnToInventory(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        addToInventory(player, stack.copy());
    }

    private static List<ItemStack> snapshotInventory(Inventory inv) {
        List<ItemStack> sim = new ArrayList<>(36);
        for (int i = 0; i < 36; i++) {
            sim.add(inv.getItem(i).copy());
        }
        return sim;
    }

    /** Simulates adding a stack to the 36-slot inventory snapshot; returns true if it fully fits. */
    private static boolean simulateAdd(List<ItemStack> sim, ItemStack stack) {
        ItemStack remaining = stack.copy();
        for (int i = 0; i < sim.size() && !remaining.isEmpty(); i++) {
            ItemStack s = sim.get(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, remaining) && s.getCount() < s.getMaxStackSize()) {
                int move = Math.min(remaining.getCount(), s.getMaxStackSize() - s.getCount());
                s.grow(move);
                remaining.shrink(move);
            }
        }
        for (int i = 0; i < sim.size() && !remaining.isEmpty(); i++) {
            if (sim.get(i).isEmpty()) {
                int move = Math.min(remaining.getCount(), remaining.getMaxStackSize());
                sim.set(i, remaining.copyWithCount(move));
                remaining.shrink(move);
            }
        }
        return remaining.isEmpty();
    }
}
