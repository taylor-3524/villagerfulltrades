package com.example.villagerfulltrades.trade;

import com.example.villagerfulltrades.VillagerFullTrades;
import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.server.VftTradeService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.TradeSets;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * Server-side FULL mode logic: pool building, tradeId assignment, persistent states/unlocks,
 * snapshots and mode determination.
 */
public final class FullTradeManager {
    public static final int UNLOCK_COST_PER_LEVEL = 5;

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

    /**
     * Eagerly promotes a freshly spawned (not disk-loaded) entity to FULL as soon as it can own a trade pool.
     * Without this, a fresh professed villager / wandering trader saved before its first trade-screen open
     * would have no VFTMode marker and be misclassified as LEGACY after reload.
     */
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
            boolean unemployed = villager.getVillagerData().profession().unwrapKey()
                    .map(key -> key.equals(VillagerProfession.NONE) || key.equals(VillagerProfession.NITWIT))
                    .orElse(false);
            if (unemployed) {
                return;
            }
        } else if (!(entity instanceof WanderingTrader)) {
            return;
        }
        data.mode = VillagerVftData.MODE_FULL;
        buildFull(entity, level);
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
        // Freshly spawned entity
        if (entity instanceof Villager villager) {
            boolean unemployed = villager.getVillagerData().profession().unwrapKey()
                    .map(key -> key.equals(VillagerProfession.NONE) || key.equals(VillagerProfession.NITWIT))
                    .orElse(false);
            if (unemployed) {
                return true;
            }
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

    public static void buildFull(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        List<ExpandedTradeTemplate> pool = new ArrayList<>();
        data.templatesById.clear();
        int[] nextId = {1};
        Set<TradeIdentity> seenListings = new HashSet<>();
        if (entity instanceof Villager villager) {
            VillagerProfession profession = villager.getVillagerData().profession().value();
            for (int lvl = 1; lvl <= 5; lvl++) {
                ResourceKey<TradeSet> setKey = profession.getTrades(lvl);
                if (setKey == null) {
                    continue;
                }
                appendSet(entity, level, setKey, lvl, UNLOCK_COST_PER_LEVEL * lvl, pool, nextId, data, seenListings);
            }
        } else if (entity instanceof WanderingTrader) {
            appendSet(entity, level, TradeSets.WANDERING_TRADER_BUYING, 1, 0, pool, nextId, data, seenListings);
            appendSet(entity, level, TradeSets.WANDERING_TRADER_UNCOMMON, 1, 0, pool, nextId, data, seenListings);
            appendSet(entity, level, TradeSets.WANDERING_TRADER_COMMON, 1, 0, pool, nextId, data, seenListings);
        }
        data.fullTrades = pool;
        data.templatesById = new HashMap<>();
        for (ExpandedTradeTemplate template : pool) {
            data.templatesById.put(template.tradeId, template);
        }
        data.initialized = true;
        ensureVisibleOffers(entity, level, true);
    }

    private static void appendSet(
            AbstractVillager entity,
            ServerLevel level,
            ResourceKey<TradeSet> setKey,
            int requiredLevel,
            int unlockCost,
            List<ExpandedTradeTemplate> pool,
            int[] nextId,
            VillagerVftData data,
            Set<TradeIdentity> seenListings
    ) {
        Optional<TradeSet> setOptional = level.registryAccess().lookupOrThrow(Registries.TRADE_SET).getOptional(setKey);
        if (setOptional.isEmpty()) {
            VillagerFullTrades.LOGGER.warn("交易集缺失：tradeSet={}", setKey.identifier());
            return;
        }
        TradeSet tradeSet = setOptional.get();
        for (Holder<VillagerTrade> holder : tradeSet.trades()) {
            VillagerTrade trade = holder.value();
            ResourceKey<VillagerTrade> tradeKey = holder.unwrapKey().orElse(null);
            VariantEnumerator.Result result = VariantEnumerator.enumerate(entity, level, trade, tradeKey, setKey);
            List<VariantEnumerator.Variant> variants = result.variants();
            for (int i = 0; i < variants.size(); i++) {
                VariantEnumerator.Variant variant = variants.get(i);
                var ctx = TradeEvaluator.createContext(level, entity);
                MerchantOffer probe = TradeEvaluator.evaluate(trade, variant.pins(), ctx);
                if (probe == null && !result.worldStateRandom()) {
                    continue;
                }
                // 完全相同的产出+代价只展示一次：低等级组先处理，重复的高等级副本直接丢弃。
                if (probe != null && !seenListings.add(TradeIdentity.of(probe))) {
                    continue;
                }
                ExpandedTradeTemplate template = new ExpandedTradeTemplate(
                        nextId[0]++,
                        requiredLevel,
                        unlockCost,
                        trade,
                        setKey,
                        tradeKey,
                        variant.key(),
                        i,
                        variant.pins(),
                        result.worldStateRandom()
                );
                pool.add(template);
                data.templatesById.put(template.tradeId, template);
            }
        }
    }

    /**
     * Builds (or appends) snapshot offers for all currently visible templates.
     *
     * @param replaceAll true: rebuild every visible offer with fresh numeric rolls (on open / full rebuild);
     *                   false: keep existing offers and only append offers for newly visible templates.
     */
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
                var ctx = TradeEvaluator.createContext(level, entity);
                MerchantOffer fresh = TradeEvaluator.evaluate(template, ctx);
                if (fresh == null) {
                    // World-state dependent trade currently unavailable; state is created once it succeeds.
                    continue;
                }
                state = new OfferState(0, fresh.getMaxUses(), 0, 0);
                data.states.put(template.tradeId, state);
            }
            var ctx = TradeEvaluator.createContext(level, entity);
            MerchantOffer fresh = TradeEvaluator.evaluate(template, ctx);
            if (fresh == null) {
                continue;
            }
            MerchantOffer offer = new MerchantOffer(
                    fresh.getItemCostA(),
                    fresh.getItemCostB(),
                    fresh.getResult(),
                    state.uses,
                    state.maxUses,
                    fresh.getXp(),
                    fresh.getPriceMultiplier(),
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

    /** Called right before opening the trade UI: absorbs vanilla price adjustments and re-rolls the session snapshot. */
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
            // A fresh villager just acquired a profession: become FULL immediately and persist the marker.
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
        // Only NBT loads that come from real disk/chunk loading count as "old save" entities.
        // Runtime NBT loads (/summon, structure templates) are freshly generated entities.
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
            // Discard the vanilla Offers blob; the visible offers are rebuilt deterministically.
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

    /**
     * Player-facing listing identity: identical output plus identical cost items means the same product
     * (e.g. the same enchanted book offered by multiple level groups), which must be listed only once.
     * Costs compare item and components but not count: counts are re-rolled per session by vanilla demand,
     * and buy-only trades are already distinguished by their different sold items.
     */
    private record TradeIdentity(ItemStack result, ItemStack costA, ItemStack costB) {
        static TradeIdentity of(MerchantOffer offer) {
            ItemStack costB = offer.getItemCostB().map(ItemCost::itemStack).orElse(ItemStack.EMPTY);
            return new TradeIdentity(offer.getResult(), offer.getItemCostA().itemStack(), costB);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            return obj instanceof TradeIdentity other
                    && ItemStack.matches(this.result, other.result)
                    && sameCost(this.costA, other.costA)
                    && sameCost(this.costB, other.costB);
        }

        @Override
        public int hashCode() {
            int hash = this.result.hashCode();
            hash = hash * 31 + costHash(this.costA);
            return hash * 31 + costHash(this.costB);
        }

        /** Costs ignore count in equals, so the hash must ignore count as well. */
        private static int costHash(ItemStack stack) {
            return stack.copyWithCount(1).hashCode();
        }

        private static boolean sameCost(ItemStack a, ItemStack b) {
            return a.copyWithCount(1).equals(b.copyWithCount(1));
        }
    }
}
