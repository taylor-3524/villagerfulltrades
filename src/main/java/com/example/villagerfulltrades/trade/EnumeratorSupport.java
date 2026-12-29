package com.example.villagerfulltrades.trade;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.enchantment.Enchantment;

final class EnumeratorSupport {
    private EnumeratorSupport() {
    }

    static List<Holder<Enchantment>> enchantmentPool(ServerLevel level, Optional<HolderSet<Enchantment>> options) {
        if (options.isPresent()) {
            List<Holder<Enchantment>> list = new ArrayList<>();
            for (Holder<Enchantment> holder : options.get()) {
                list.add(holder);
            }
            return list;
        }
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .map(holder -> (Holder<Enchantment>) holder)
                .toList();
    }

    static String idOf(Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.identifier().toString()).orElse("direct");
    }
}
