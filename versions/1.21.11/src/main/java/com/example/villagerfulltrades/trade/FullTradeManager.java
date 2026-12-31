package com.example.villagerfulltrades.trade;

import com.example.villagerfulltrades.VillagerFullTrades;
import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.server.VftTradeService;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerTrades;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

/**
 * Server-side FULL mode logic for Minecraft 1.21.11 and older, where villager trades are still produced by
 * hard-coded {@code VillagerTrades.ItemListing} factories.
 *
 * <p>Every listing of every profession level (or every wandering-trader listing) is sampled with a
 * deterministic random source. Each distinct player-visible identity becomes one independent trade template.
 * Prices, counts, xp and uses are produced by the vanilla factory itself. Random identity dimensions
 * (enchanted books, tipped arrows, dyed armour, stew effects, enchanted gear, ...) are enumerated by the
 * sampling; numeric-only randomness is naturally covered by the first sample of each identity. The same
 * de-duplication rules as the 26.x data-driven build apply: identical output + payment item kinds are listed
 * once, and for enchanted books only the highest level of each enchantment is kept.</p>
 */
public final class FullTradeManager {
    public static final int UNLOCK_COST_PER_LEVEL = 5;

    private static final int SAMPLE_MIN = 250;
    private static final int SAMPLE_MAX = 8000;
    private static final int SAMPLE_PATIENCE = 1300;

    /** Cache of sampled pools keyed by profession/type/level/rebalance flag. Values are templates with id 0. */
    private static final Map<String, List<ExpandedTradeTemplate>> POOL_CACHE = new ConcurrentHashMap<>();

    private FullTradeManager() {
    }

    public static VillagerVftData data(AbstractVillager entity) {
        return ((VftVillagerAccess) entity).vftData();
    }

    public static int currentLevel(AbstractVillager entity) {
        if (entity instanceof Villager villager) {
            return Math.max(1, villager.getVillagerData().level());
        }
        return 1;
    }

    public static void initializeFresh(AbstractVillager entity) {
        if (entity.level() instanceof ServerLevel level) {
            initializeFresh(entity, level);
        }
    }

    /** Fabric entity-load hook: initialize fresh entities FULL immediately when they enter the level. */
    public static void onEntityLoad(AbstractVillager entity, ServerLevel level) {
        initializeFresh(entity, level);
    }

    private static void initializeFresh(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (data.mode != VillagerVftData.MODE_UNMARKED || data.loadedFromDisk) {
            return;
        }
        if (entity instanceof Villager villager) {
            if (isUnemployed(villager)) {
                return;
            }
        } else if (!(entity instanceof WanderingTrader)) {
            return;
        }
        data.mode = VillagerVftData.MODE_FULL;
        buildFull(entity, level);
    }

    private static boolean isUnemployed(Villager villager) {
        return villager.getVillagerData().profession().unwrapKey()
                .map(key -> key.equals(VillagerProfession.NONE) || key.equals(VillagerProfession.NITWIT))
                .orElse(false);
    }

    // ------------------------------------------------------------------
    // Mode determination / updateTrades entry
    // ------------------------------------------------------------------

    /**
     * @return true if the vanilla updateTrades body must be cancelled, false to let vanilla run (LEGACY).
     */
    public static boolean handleUpdateTrades(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (data.mode == VillagerVftData.MODE_LEGACY) {
            return false;
        }
        if (data.mode == VillagerVftData.MODE_FULL) {
            if (!data.initialized || data.fullTrades == null) {
                buildFull(entity, level);
            } else {
                onReentry(entity, level);
            }
            return true;
        }
        if (data.loadedFromDisk) {
            data.mode = VillagerVftData.MODE_LEGACY;
            return false;
        }
        if (entity instanceof Villager villager && isUnemployed(villager)) {
            return true;
        }
        data.mode = VillagerVftData.MODE_FULL;
        buildFull(entity, level);
        return true;
    }

    public static void onReentry(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        absorbStates(entity);
        ensureVisibleOffers(entity, level, false);
        ServerPlayer trader = activeMenuPlayer(entity);
        if (trader != null && !data.batchInProgress) {
            VftTradeService.resync(trader, (CustomMerchantMenu) trader.containerMenu);
        }
    }

    // ------------------------------------------------------------------
    // Pool building (sampling every vanilla listing)
    // ------------------------------------------------------------------

    public static void buildFull(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        List<ExpandedTradeTemplate> candidates = new ArrayList<>();
        if (entity instanceof Villager villager) {
            ResourceKey<VillagerProfession> profKey = villager.getVillagerData().profession().unwrapKey().orElse(null);
            if (profKey != null) {
                boolean rebalance = level.enabledFeatures().contains(FeatureFlags.TRADE_REBALANCE);
                String typeKey = villager.getVillagerData().type().unwrapKey()
                        .map(ResourceKey::identifier).map(Object::toString).orElse("none");
                for (int lvl = 1; lvl <= 5; lvl++) {
                    final int tier = lvl;
                    String cacheKey = "V|" + profKey.identifier() + "|" + typeKey + "|" + tier + "|" + rebalance;
                    List<ExpandedTradeTemplate> pool = POOL_CACHE.computeIfAbsent(cacheKey, k ->
                            sampleVillagerPool(level, villager, profKey, typeKey, tier, rebalance));
                    for (ExpandedTradeTemplate template : pool) {
                        candidates.add(template.withIds(0, tier, UNLOCK_COST_PER_LEVEL * tier));
                    }
                }
            }
        } else if (entity instanceof WanderingTrader) {
            String cacheKey = "W";
            List<ExpandedTradeTemplate> pool = POOL_CACHE.computeIfAbsent(cacheKey, k ->
                    sampleWanderingPool(level, entity));
            for (ExpandedTradeTemplate template : pool) {
                candidates.add(template.withIds(0, 1, 0));
            }
        }
        data.fullTrades = dedupeCandidates(candidates);
        data.templatesById = new HashMap<>();
        for (ExpandedTradeTemplate template : data.fullTrades) {
            data.templatesById.put(template.tradeId, template);
        }
        data.initialized = true;
        ensureVisibleOffers(entity, level, true);
    }

    private static List<ExpandedTradeTemplate> sampleVillagerPool(
            ServerLevel level,
            Villager villager,
            ResourceKey<VillagerProfession> profKey,
            String typeKey,
            int lvl,
            boolean rebalance
    ) {
        Int2ObjectMap<VillagerTrades.ItemListing[]> byLevel = null;
        if (rebalance) {
            byLevel = VillagerTrades.EXPERIMENTAL_TRADES.get(profKey);
        }
        if (byLevel == null) {
            byLevel = VillagerTrades.TRADES.get(profKey);
        }
        if (byLevel == null) {
            return List.of();
        }
        VillagerTrades.ItemListing[] listings = byLevel.get(lvl);
        if (listings == null || listings.length == 0) {
            return List.of();
        }
        long baseSeed = (profKey.identifier().toString() + "|" + typeKey + "|" + lvl + "|" + rebalance).hashCode();
        return sampleListings(level, villager, listings, baseSeed);
    }

    private static List<ExpandedTradeTemplate> sampleWanderingPool(ServerLevel level, Entity entity) {
        List<ExpandedTradeTemplate> out = new ArrayList<>();
        long seed = 0x57A4DE2L;
        for (Pair<VillagerTrades.ItemListing[], Integer> pair : VillagerTrades.WANDERING_TRADER_TRADES) {
            VillagerTrades.ItemListing[] listings = pair.getLeft();
            if (listings == null) {
                continue;
            }
            out.addAll(sampleListings(level, entity, listings, seed));
            seed = seed * 31 + pair.getRight();
        }
        return out;
    }

    private static List<ExpandedTradeTemplate> sampleListings(
            ServerLevel level,
            Entity entity,
            VillagerTrades.ItemListing[] listings,
            long baseSeed
    ) {
        List<ExpandedTradeTemplate> out = new ArrayList<>();
        for (int idx = 0; idx < listings.length; idx++) {
            VillagerTrades.ItemListing listing = listings[idx];
            if (listing == null) {
                continue;
            }
            long seed = baseSeed * 0x9E3779B97F4A7C15L + idx;
            RandomSource random = RandomSource.create(seed);
            LinkedHashMap<OfferKey, MerchantOffer> distinct = new LinkedHashMap<>();
            int stale = 0;
            int samples = 0;
            while (samples < SAMPLE_MAX) {
                MerchantOffer offer;
                try {
                    offer = listing.getOffer(level, entity, random);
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
            int ordinal = 0;
            for (MerchantOffer offer : distinct.values()) {
                out.add(new ExpandedTradeTemplate(0, 0, 0, offer, listing.getClass().getName() + "#" + idx + ":" + ordinal++));
            }
        }
        return out;
    }

    private static MerchantOffer copyPrototype(MerchantOffer offer) {
        MerchantOffer copy = new MerchantOffer(
                offer.getItemCostA(),
                offer.getItemCostB(),
                offer.getResult().copy(),
                0,
                Math.max(1, offer.getMaxUses()),
                offer.getXp(),
                offer.getPriceMultiplier(),
                0
        );
        copy.setSpecialPriceDiff(0);
        return copy;
    }

    /** Player-visible listing identity: exact output item (count + components) and payment item kinds. */
    private record OfferKey(ItemStack output, Item costA, Item costB) {
        static OfferKey of(MerchantOffer offer) {
            Item costB = offer.getItemCostB().map(cost -> cost.itemStack().getItem()).orElse(Items.AIR);
            return new OfferKey(offer.getResult().copy(), offer.getItemCostA().itemStack().getItem(), costB);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            return obj instanceof OfferKey other
                    && ItemStack.matches(this.output, other.output)
                    && this.costA == other.costA
                    && this.costB == other.costB;
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.output.getItem(), this.output.getCount(), this.costA, this.costB);
        }
    }

    private record Candidate(ExpandedTradeTemplate template, MerchantOffer offer) {
    }

    /**
     * De-duplicates candidates across all levels:
     * - identical output + identical payment item kinds are listed once (first occurrence wins, i.e. lower tier);
     * - for enchanted books, only the highest level of each enchantment is kept.
     */
    private static List<ExpandedTradeTemplate> dedupeCandidates(List<ExpandedTradeTemplate> candidates) {
        List<Candidate> kept = new ArrayList<>(candidates.size());
        Map<OfferKey, Candidate> byListing = new LinkedHashMap<>();
        Map<Holder<Enchantment>, Candidate> bestBooks = new HashMap<>();
        for (ExpandedTradeTemplate template : candidates) {
            MerchantOffer probe = template.prototype;
            Candidate candidate = new Candidate(template, probe);
            Holder<Enchantment> bookEnchant = storedEnchantment(probe.getResult());
            if (bookEnchant != null) {
                Candidate previous = bestBooks.get(bookEnchant);
                if (previous != null && enchantLevelOf(previous.offer.getResult(), bookEnchant)
                        >= enchantLevelOf(probe.getResult(), bookEnchant)) {
                    continue;
                }
                bestBooks.put(bookEnchant, candidate);
                if (previous != null) {
                    byListing.values().removeIf(previous::equals);
                    kept.remove(previous);
                }
            }
            OfferKey identity = OfferKey.of(probe);
            if (byListing.containsKey(identity)) {
                continue;
            }
            byListing.put(identity, candidate);
            kept.add(candidate);
        }
        List<ExpandedTradeTemplate> out = new ArrayList<>(kept.size());
        int tradeId = 1;
        for (Candidate candidate : kept) {
            ExpandedTradeTemplate template = candidate.template;
            out.add(template.withIds(tradeId++, template.requiredLevel, template.unlockCostLevels));
        }
        return out;
    }

    private static @Nullable Holder<Enchantment> storedEnchantment(ItemStack result) {
        if (!result.is(Items.ENCHANTED_BOOK)) {
            return null;
        }
        ItemEnchantments stored = result.get(DataComponents.STORED_ENCHANTMENTS);
        if (stored == null || stored.keySet().size() != 1) {
            return null;
        }
        return stored.keySet().iterator().next();
    }

    private static int enchantLevelOf(ItemStack result, Holder<Enchantment> enchantment) {
        ItemEnchantments stored = result.get(DataComponents.STORED_ENCHANTMENTS);
        if (stored == null) {
            return -1;
        }
        return stored.getLevel(enchantment);
    }

    // ------------------------------------------------------------------
    // Visible offers
    // ------------------------------------------------------------------

    public static void ensureVisibleOffers(AbstractVillager entity, ServerLevel level, boolean replaceAll) {
        VillagerVftData data = data(entity);
        if (data.fullTrades == null) {
            return;
        }
        VftVillagerAccess access = (VftVillagerAccess) entity;
        MerchantOffers existing = replaceAll ? new MerchantOffers() : access.vftGetOffersRaw();
        if (existing == null) {
            existing = new MerchantOffers();
        }
        Set<Integer> presentIds = new HashSet<>();
        if (!replaceAll) {
            for (MerchantOffer offer : existing) {
                presentIds.add(((VftOfferAccess) offer).vftTradeId());
            }
        }
        int levelValue = currentLevel(entity);
        for (ExpandedTradeTemplate template : data.fullTrades) {
            if (template.requiredLevel > levelValue) {
                continue;
            }
            if (!replaceAll && presentIds.contains(template.tradeId)) {
                continue;
            }
            OfferState state = data.states.get(template.tradeId);
            if (state == null) {
                state = new OfferState(0, Math.max(1, template.prototype.getMaxUses()), 0, 0);
                data.states.put(template.tradeId, state);
            }
            MerchantOffer proto = template.prototype;
            MerchantOffer offer = new MerchantOffer(
                    proto.getItemCostA(),
                    proto.getItemCostB(),
                    proto.getResult().copy(),
                    Math.min(state.uses, state.maxUses),
                    state.maxUses,
                    proto.getXp(),
                    proto.getPriceMultiplier(),
                    state.demand
            );
            offer.setSpecialPriceDiff(state.specialPriceDiff);
            VftOfferAccess offerAccess = (VftOfferAccess) offer;
            offerAccess.vftSetTradeId(template.tradeId);
            offerAccess.vftSetRequiredLevel(template.requiredLevel);
            existing.add(offer);
            presentIds.add(template.tradeId);
        }
        if (replaceAll) {
            access.vftSetOffersRaw(existing);
        }
    }

    /** Absorbs live MerchantOffer mutations (uses/demand/specialPriceDiff/restock) into persistent states. */
    public static void absorbStates(AbstractVillager entity) {
        VillagerVftData data = data(entity);
        if (!data.isFull()) {
            return;
        }
        MerchantOffers offers = ((VftVillagerAccess) entity).vftGetOffersRaw();
        if (offers == null) {
            return;
        }
        for (MerchantOffer offer : offers) {
            int tradeId = ((VftOfferAccess) offer).vftTradeId();
            if (tradeId <= 0) {
                continue;
            }
            OfferState state = data.states.get(tradeId);
            if (state == null) {
                state = new OfferState(offer.getUses(), offer.getMaxUses(), offer.getDemand(), offer.getSpecialPriceDiff());
                data.states.put(tradeId, state);
            } else {
                state.uses = offer.getUses();
                state.maxUses = offer.getMaxUses();
                state.demand = offer.getDemand();
                state.specialPriceDiff = offer.getSpecialPriceDiff();
            }
        }
    }

    /** Called right before opening the trade UI: absorbs vanilla price adjustments and rebuilds the visible snapshot. */
    public static void prepareForOpen(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (!data.isFull()) {
            return;
        }
        if (!data.initialized || data.fullTrades == null) {
            buildFull(entity, level);
            return;
        }
        absorbStates(entity);
        ensureVisibleOffers(entity, level, true);
    }

    // ------------------------------------------------------------------
    // Lookups / unlock helpers
    // ------------------------------------------------------------------

    public static @Nullable ExpandedTradeTemplate template(AbstractVillager entity, int tradeId) {
        VillagerVftData data = data(entity);
        if (data.templatesById == null) {
            return null;
        }
        return data.templatesById.get(tradeId);
    }

    public static @Nullable MerchantOffer findFullOffer(AbstractVillager entity, int tradeId) {
        MerchantOffers offers = ((VftVillagerAccess) entity).vftGetOffersRaw();
        if (offers == null) {
            return null;
        }
        for (MerchantOffer offer : offers) {
            if (((VftOfferAccess) offer).vftTradeId() == tradeId) {
                return offer;
            }
        }
        return null;
    }

    public static boolean isUnlocked(AbstractVillager entity, ExpandedTradeTemplate template, UUID playerId) {
        if (template.unlockCostLevels <= 0) {
            return true;
        }
        Set<Integer> set = data(entity).unlocks.get(playerId);
        return set != null && set.contains(template.tradeId);
    }

    public static void addUnlock(AbstractVillager entity, UUID playerId, int tradeId) {
        data(entity).unlocks.computeIfAbsent(playerId, k -> new HashSet<>()).add(tradeId);
    }

    public static void clearUnlocks(AbstractVillager entity) {
        data(entity).unlocks.clear();
    }

    public static @Nullable ServerPlayer activeMenuPlayer(AbstractVillager entity) {
        if (entity.getTradingPlayer() instanceof ServerPlayer serverPlayer
                && serverPlayer.containerMenu instanceof CustomMerchantMenu menu
                && menu.vftMerchant() == entity) {
            return serverPlayer;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Profession change
    // ------------------------------------------------------------------

    public static void onProfessionChanged(Villager villager) {
        VillagerVftData data = data(villager);
        if (!data.isFull()) {
            initializeFresh(villager);
            return;
        }
        data.resetFullState();
        ((VftVillagerAccess) villager).vftSetOffersRaw(null);
        if (villager.level() instanceof ServerLevel serverLevel) {
            buildFull(villager, serverLevel);
            ServerPlayer trader = activeMenuPlayer(villager);
            if (trader != null) {
                VftTradeService.resync(trader, (CustomMerchantMenu) trader.containerMenu);
            }
        }
    }

    // ------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------

    public static void onLoaded(AbstractVillager entity, ValueInput input) {
        VillagerVftData data = data(entity);
        int mode = input.getIntOr("VFTMode", 0);
        data.mode = (mode == VillagerVftData.MODE_FULL || mode == VillagerVftData.MODE_LEGACY) ? mode : VillagerVftData.MODE_UNMARKED;
        data.loadedFromDisk = VftLoadContext.isLoadingFromDisk();
        data.initialized = false;
        data.batchInProgress = false;
        data.fullTrades = null;
        data.templatesById.clear();
        data.states.clear();
        data.unlocks.clear();
        data.legacyTradeIds.clear();
        data.nextLegacyTradeId = 1;
        if (data.mode == VillagerVftData.MODE_FULL) {
            readStates(input, data);
            readUnlocks(input, data);
            ((VftVillagerAccess) entity).vftSetOffersRaw(null);
        }
    }

    private static void readStates(ValueInput input, VillagerVftData data) {
        input.childrenListOrEmpty("VFTStates").forEach(child -> {
            int id = child.getIntOr("Id", -1);
            if (id <= 0) {
                return;
            }
            OfferState state = new OfferState(
                    child.getIntOr("Uses", 0),
                    child.getIntOr("MaxUses", 1),
                    child.getIntOr("Demand", 0),
                    child.getIntOr("SpecialPriceDiff", 0)
            );
            data.states.put(id, state);
        });
    }

    private static void readUnlocks(ValueInput input, VillagerVftData data) {
        input.childrenListOrEmpty("VFTUnlocks").forEach(child -> {
            String uuidStr = child.getStringOr("Player", "");
            if (uuidStr.isEmpty()) {
                return;
            }
            UUID uuid;
            try {
                uuid = UUID.fromString(uuidStr);
            } catch (IllegalArgumentException e) {
                return;
            }
            int[] trades = child.getIntArray("Trades").orElse(new int[0]);
            Set<Integer> set = new HashSet<>();
            for (int id : trades) {
                set.add(id);
            }
            if (!set.isEmpty()) {
                data.unlocks.put(uuid, set);
            }
        });
    }

    public static void onSave(AbstractVillager entity, ValueOutput output) {
        VillagerVftData data = data(entity);
        if (data.mode == VillagerVftData.MODE_UNMARKED) {
            return;
        }
        output.putInt("VFTMode", data.mode);
        if (data.mode != VillagerVftData.MODE_FULL) {
            return;
        }
        absorbStates(entity);
        if (!data.states.isEmpty()) {
            ValueOutput.ValueOutputList list = output.childrenList("VFTStates");
            List<Integer> ids = new ArrayList<>(data.states.keySet());
            ids.sort(Integer::compareTo);
            for (int id : ids) {
                OfferState state = data.states.get(id);
                ValueOutput child = list.addChild();
                child.putInt("Id", id);
                child.putInt("Uses", state.uses);
                child.putInt("MaxUses", state.maxUses);
                child.putInt("Demand", state.demand);
                child.putInt("SpecialPriceDiff", state.specialPriceDiff);
            }
        }
        if (!data.unlocks.isEmpty()) {
            ValueOutput.ValueOutputList list = output.childrenList("VFTUnlocks");
            List<UUID> uuids = new ArrayList<>(data.unlocks.keySet());
            uuids.sort((a, b) -> a.toString().compareTo(b.toString()));
            for (UUID uuid : uuids) {
                Set<Integer> trades = data.unlocks.get(uuid);
                if (trades == null || trades.isEmpty()) {
                    continue;
                }
                int[] ids = trades.stream().mapToInt(Integer::intValue).sorted().toArray();
                ValueOutput child = list.addChild();
                child.putString("Player", uuid.toString());
                child.putIntArray("Trades", ids);
            }
        }
    }

    /** Used by LEGACY snapshotting: assigns/reads entity-local trade ids. */
    public static Map<Integer, MerchantOffer> legacyOfferMap(AbstractVillager entity) {
        VillagerVftData data = data(entity);
        MerchantOffers offers = entity.getOffers();
        Map<Integer, MerchantOffer> map = new LinkedHashMap<>();
        for (MerchantOffer offer : offers) {
            map.put(data.legacyTradeId(offer), offer);
        }
        return map;
    }
}
