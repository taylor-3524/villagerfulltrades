package com.example.villagerfulltrades.core;

import com.example.villagerfulltrades.VillagerFullTrades;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import java.util.Random;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.apache.commons.lang3.tuple.Pair;

/**
 * Core server-side full-trade compatibility for Minecraft 1.20.4.
 *
 * <p>This build targets the same version as the custom-UI build and uses the vanilla merchant screen:
 * freshly spawned villagers and wandering traders receive every trade of every profession level, with all
 * random identities (enchanted books, tipped arrows, dyed armour, stew effects, enchanted gear, ...) expanded
 * by deterministic sampling of the vanilla {@code VillagerTrades.ItemListing} factories. Old-save entities
 * keep vanilla trading. Unlock fees and the custom 9x5 screen belong to the Fabric builds for 1.21.1+.</p>
 */
public final class FullTradeCore {
    public static final int UNLOCK_COST_PER_LEVEL = 5;
    private static final int SAMPLE_MIN = 250;
    private static final int SAMPLE_MAX = 8000;
    private static final int SAMPLE_PATIENCE = 1300;
    private static final Map<String, List<PoolOffer>> POOL_CACHE = new ConcurrentHashMap<>();

    private FullTradeCore() {
    }

    public static final class PoolOffer {
        private final int level;
        private final MerchantOffer prototype;

        public PoolOffer(int level, MerchantOffer prototype) {
            this.level = level;
            this.prototype = prototype;
        }

        public int level() {
            return this.level;
        }

        public MerchantOffer prototype() {
            return this.prototype;
        }
    }

    public static VillagerVftData data(AbstractVillager entity) {
        return ((VftVillagerAccess) entity).vftData();
    }

    public static int currentLevel(AbstractVillager entity) {
        if (entity instanceof Villager) {
            return Math.max(1, ((Villager) entity).getVillagerData().getLevel());
        }
        return 1;
    }

    private static boolean isUnemployed(Villager villager) {
        VillagerProfession profession = villager.getVillagerData().getProfession();
        return profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    public static void onEntityLoad(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (data.mode != VillagerVftData.MODE_UNMARKED || data.loadedFromDisk) {
            return;
        }
        if (entity instanceof Villager && isUnemployed((Villager) entity)) {
            return;
        }
        if (!(entity instanceof Villager) && !(entity instanceof WanderingTrader)) {
            return;
        }
        data.mode = VillagerVftData.MODE_FULL;
        rebuild(entity);
    }

    public static boolean handleUpdateTrades(AbstractVillager entity) {
        VillagerVftData data = data(entity);
        if (data.mode == VillagerVftData.MODE_LEGACY) {
            return false;
        }
        if (data.mode == VillagerVftData.MODE_FULL) {
            int level = currentLevel(entity);
            if (!data.initialized || data.builtLevel < level) {
                if (data.pool == null) {
                    data.pool = buildPool(entity);
                }
                inject(entity, data, data.builtLevel, level);
                data.builtLevel = level;
                data.initialized = true;
            }
            return true;
        }
        if (data.loadedFromDisk) {
            data.mode = VillagerVftData.MODE_LEGACY;
            return false;
        }
        if (entity instanceof Villager && isUnemployed((Villager) entity)) {
            return true;
        }
        data.mode = VillagerVftData.MODE_FULL;
        rebuild(entity);
        return true;
    }

    public static void onProfessionChanged(Villager villager) {
        VillagerVftData data = data(villager);
        data.reset();
        ((VftVillagerAccess) villager).vftSetOffers(new MerchantOffers());
        if (isUnemployed(villager)) {
            if (data.mode == VillagerVftData.MODE_FULL) {
                data.mode = VillagerVftData.MODE_UNMARKED;
            }
            return;
        }
        if (data.mode == VillagerVftData.MODE_LEGACY) {
            return;
        }
        data.mode = VillagerVftData.MODE_FULL;
        rebuild(villager);
    }

    private static void rebuild(AbstractVillager entity) {
        VillagerVftData data = data(entity);
        data.pool = buildPool(entity);
        int level = currentLevel(entity);
        inject(entity, data, 0, level);
        data.builtLevel = level;
        data.initialized = true;
    }

    private static void inject(AbstractVillager entity, VillagerVftData data, int oldLevel, int newLevel) {
        VftVillagerAccess access = (VftVillagerAccess) entity;
        MerchantOffers offers = access.vftGetOffers();
        if (offers == null) {
            offers = new MerchantOffers();
            access.vftSetOffers(offers);
        }
        for (PoolOffer offer : data.pool) {
            if (offer.level() > newLevel || offer.level() <= oldLevel) {
                continue;
            }
            MerchantOffer proto = offer.prototype();
            offers.add(new MerchantOffer(
                    proto.getBaseCostA().copy(),
                    proto.getCostB().copy(),
                    proto.getResult().copy(),
                    0,
                    Math.max(1, proto.getMaxUses()),
                    proto.getXp(),
                    proto.getPriceMultiplier()
            ));
        }
    }

    // ------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------

    public static void onSave(AbstractVillager entity, CompoundTag output) {
        VillagerVftData data = data(entity);
        if (data.mode != VillagerVftData.MODE_UNMARKED) {
            output.putInt("VFTMode", data.mode);
        }
    }

    public static void onLoaded(AbstractVillager entity, CompoundTag input) {
        VillagerVftData data = data(entity);
        int mode = input.getInt("VFTMode");
        data.mode = (mode == VillagerVftData.MODE_FULL || mode == VillagerVftData.MODE_LEGACY)
                ? mode : VillagerVftData.MODE_UNMARKED;
        data.loadedFromDisk = true;
        data.reset();
        if (data.mode == VillagerVftData.MODE_FULL) {
            MerchantOffers offers = ((VftVillagerAccess) entity).vftGetOffers();
            if (offers != null && !offers.isEmpty()) {
                // Vanilla restored our expanded offers; keep them and only append newly reached tiers on level-up.
                data.initialized = true;
                data.builtLevel = currentLevel(entity);
            }
        }
    }

    // ------------------------------------------------------------------
    // Sampling pool
    // ------------------------------------------------------------------

    private static List<PoolOffer> buildPool(AbstractVillager entity) {
        if (entity instanceof Villager) {
            Villager villager = (Villager) entity;
            VillagerProfession profession = villager.getVillagerData().getProfession();
            String profId = profession.toString();
            String typeKey = villager.getVillagerData().getType().toString();
            List<PoolOffer> all = new ArrayList<>();
            for (int lvl = 1; lvl <= 5; lvl++) {
                final int tier = lvl;
                String key = "V|" + profId + "|" + typeKey + "|" + tier;
                all.addAll(POOL_CACHE.computeIfAbsent(key, k ->
                        sampleVillagerLevel(villager, profession, profId, typeKey, tier)));
            }
            return dedupe(all);
        }
        if (entity instanceof WanderingTrader) {
            return POOL_CACHE.computeIfAbsent("W", k -> dedupe(sampleWandering(entity)));
        }
        return Collections.<PoolOffer>emptyList();
    }

    private static List<PoolOffer> sampleVillagerLevel(Villager villager, VillagerProfession profession,
                                                       String profId, String typeKey, int lvl) {
        Int2ObjectMap<VillagerTrades.ItemListing[]> byLevel = VillagerTrades.TRADES.get(profession);
        if (byLevel == null) {
            return Collections.<PoolOffer>emptyList();
        }
        VillagerTrades.ItemListing[] listings = byLevel.get(lvl);
        if (listings == null || listings.length == 0) {
            return Collections.<PoolOffer>emptyList();
        }
        long baseSeed = (profId + "|" + typeKey + "|" + lvl).hashCode();
        return sampleListings(villager, listings, baseSeed, lvl);
    }

    private static List<PoolOffer> sampleWandering(Entity entity) {
        List<PoolOffer> out = new ArrayList<>();
        long seed = 0x57A4DE2L;
        for (VillagerTrades.ItemListing[] listings : VillagerTrades.WANDERING_TRADER_TRADES.values()) {
            if (listings != null) {
                out.addAll(sampleListings(entity, listings, seed, 1));
            }
            seed = seed * 31 + 1;
        }
        return out;
    }

    private static List<PoolOffer> sampleListings(Entity entity, VillagerTrades.ItemListing[] listings, long baseSeed, int lvl) {
        List<PoolOffer> out = new ArrayList<>();
        for (int idx = 0; idx < listings.length; idx++) {
            VillagerTrades.ItemListing listing = listings[idx];
            if (listing == null) {
                continue;
            }
            Random random = new Random(baseSeed * 0x9E3779B97F4A7C15L + idx);
            LinkedHashMap<OfferKey, MerchantOffer> distinct = new LinkedHashMap<>();
            int stale = 0;
            int samples = 0;
            while (samples < SAMPLE_MAX) {
                MerchantOffer offer;
                try {
                    offer = listing.getOffer(entity, random);
                } catch (RuntimeException e) {
                    VillagerFullTrades.LOGGER.warn("交易模板采样失败：{}", listing.getClass().getName(), e);
                    break;
                }
                samples++;
                if (offer == null || offer.getResult().isEmpty()) {
                    if (samples >= SAMPLE_MIN) {
                        stale++;
                    }
                } else {
                    OfferKey key = OfferKey.of(offer);
                    if (distinct.containsKey(key)) {
                        stale++;
                    } else {
                        distinct.put(key, copyPrototype(offer));
                        stale = 0;
                    }
                }
                if (samples >= SAMPLE_MIN && stale >= SAMPLE_PATIENCE) {
                    break;
                }
            }
            for (MerchantOffer offer : distinct.values()) {
                out.add(new PoolOffer(lvl, offer));
            }
        }
        return out;
    }

    private static MerchantOffer copyPrototype(MerchantOffer offer) {
        return new MerchantOffer(
                offer.getBaseCostA().copy(),
                offer.getCostB().copy(),
                offer.getResult().copy(),
                0,
                Math.max(1, offer.getMaxUses()),
                offer.getXp(),
                offer.getPriceMultiplier()
        );
    }

    private static final class OfferKey {
        private final ItemStack output;
        private final Item costA;
        private final Item costB;

        private OfferKey(ItemStack output, Item costA, Item costB) {
            this.output = output;
            this.costA = costA;
            this.costB = costB;
        }

        static OfferKey of(MerchantOffer offer) {
            ItemStack costB = offer.getCostB();
            return new OfferKey(offer.getResult().copy(), offer.getBaseCostA().getItem(),
                    costB.isEmpty() ? Items.AIR : costB.getItem());
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof OfferKey)) {
                return false;
            }
            OfferKey other = (OfferKey) obj;
            return ItemStack.matches(this.output, other.output)
                    && this.costA == other.costA
                    && this.costB == other.costB;
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.output.getItem(), this.output.getCount(), this.costA, this.costB);
        }
    }

    private static final class Candidate {
        final PoolOffer offer;
        final MerchantOffer probe;

        Candidate(PoolOffer offer, MerchantOffer probe) {
            this.offer = offer;
            this.probe = probe;
        }
    }

    private static List<PoolOffer> dedupe(List<PoolOffer> candidates) {
        List<Candidate> kept = new ArrayList<>();
        Map<OfferKey, Candidate> byListing = new LinkedHashMap<>();
        Map<String, Candidate> bestBooks = new HashMap<>();
        for (PoolOffer poolOffer : candidates) {
            MerchantOffer probe = poolOffer.prototype();
            Candidate candidate = new Candidate(poolOffer, probe);
            String enchantId = singleBookEnchantment(probe.getResult());
            if (enchantId != null) {
                Candidate previous = bestBooks.get(enchantId);
                if (previous != null && bookLevel(previous.probe.getResult()) >= bookLevel(probe.getResult())) {
                    continue;
                }
                bestBooks.put(enchantId, candidate);
                if (previous != null) {
                    removeCandidate(byListing, kept, previous);
                }
            }
            OfferKey identity = OfferKey.of(probe);
            if (byListing.containsKey(identity)) {
                continue;
            }
            byListing.put(identity, candidate);
            kept.add(candidate);
        }
        List<PoolOffer> out = new ArrayList<>(kept.size());
        for (Candidate candidate : kept) {
            out.add(candidate.offer);
        }
        return out;
    }

    private static void removeCandidate(Map<OfferKey, Candidate> byListing, List<Candidate> kept, final Candidate target) {
        java.util.Iterator<Map.Entry<OfferKey, Candidate>> it = byListing.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() == target) {
                it.remove();
            }
        }
        java.util.Iterator<Candidate> kit = kept.iterator();
        while (kit.hasNext()) {
            if (kit.next() == target) {
                kit.remove();
            }
        }
    }

    private static String singleBookEnchantment(ItemStack result) {
        if (result.getItem() != Items.ENCHANTED_BOOK) {
            return null;
        }
        CompoundTag tag = result.getTag();
        if (tag == null) {
            return null;
        }
        ListTag list = tag.getList("StoredEnchantments", 10);
        if (list.size() != 1) {
            return null;
        }
        String id = list.getCompound(0).getString("id");
        return id.isEmpty() ? null : id;
    }

    private static int bookLevel(ItemStack result) {
        CompoundTag tag = result.getTag();
        if (tag == null) {
            return -1;
        }
        ListTag list = tag.getList("StoredEnchantments", 10);
        if (list.isEmpty()) {
            return -1;
        }
        return list.getCompound(0).getInt("lvl");
    }
}
