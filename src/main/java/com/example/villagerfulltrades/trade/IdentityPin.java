package com.example.villagerfulltrades.trade;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * A fixed item-identity choice for one identity-determining item modifier of a VillagerTrade.
 */
public sealed interface IdentityPin permits IdentityPin.EnchantPin, IdentityPin.PotionPin, IdentityPin.DyePin, IdentityPin.StewPin {
    record EnchantPin(Holder<Enchantment> enchantment, int level) implements IdentityPin {}

    record PotionPin(Holder<Potion> potion) implements IdentityPin {}

    record DyePin(int rgb, List<DyeColor> dyes) implements IdentityPin {}

    record StewPin(int effectIndex) implements IdentityPin {}
}
