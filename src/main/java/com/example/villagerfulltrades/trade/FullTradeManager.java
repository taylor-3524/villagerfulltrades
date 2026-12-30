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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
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
        List<ExpandedTradeTemplate> candidates = new ArrayList<>();
        if (entity instanceof Villager villager) {
            VillagerProfession profession = villager.getVillagerData().profession().value();
            for (int lvl = 1; lvl <= 5; lvl++) {
                ResourceKey<TradeSet> setKey = profession.getTrades(lvl);
                if (setKey == null) {
                    continue;
                }
                appendSet(entity, level, setKey, lvl, UNLOCK_COST_PER_LEVEL * lvl, candidates);
            }
        } else if (entity instanceof WanderingTrader) {
            appendSet(entity, level, TradeSets.WANDERING_TRADER_BUYING, 1, 0, candidates);
            appendSet(entity, level, TradeSets.WANDERING_TRADER_UNCOMMON, 1, 0, candidates);
            appendSet(entity, level, TradeSets.WANDERING_TRADER_COMMON, 1, 0, candidates);
        }
        data.fullTrades = dedupeCandidates(entity, level, candidates);
        data.templatesById = new HashMap<>();
        for (ExpandedTradeTemplate template : data.fullTrades) {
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
            List<ExpandedTradeTemplate> pool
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
                ExpandedTradeTemplate template = new ExpandedTradeTemplate(
                        0,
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
            }
        }
    }

    /** 去重期间的一个候选：模板加其探针求值出的实际报价。 */
    private record Candidate(ExpandedTradeTemplate template, MerchantOffer probe) {
    }

    /**
     * 对展开候选按玩家可见商品去重：
     * - 产出相同且支付物种类相同的（原版价格数量每次开界面会随机波动，不算差异）只保留一个；
     * - 同一附魔的多个等级副本只保留等级最高的那本（如锋利 II 与锋利 III 只留锋利 III）。
     * 其余情况（如收购买卖卖出不同物品）视为不同商品，全部保留。
     */
    private static List<ExpandedTradeTemplate> dedupeCandidates(
            AbstractVillager entity,
            ServerLevel level,
            List<ExpandedTradeTemplate> candidates
    ) {
        List<Candidate> kept = new ArrayList<>(candidates.size());
        Map<TradeIdentity, Candidate> byListing = new LinkedHashMap<>();
        Map<Holder<Enchantment>, Candidate> bestBooks = new HashMap<>();
        for (ExpandedTradeTemplate template : candidates) {
            var ctx = TradeEvaluator.createContext(level, entity);
            MerchantOffer probe = TradeEvaluator.evaluate(template, ctx);
            if (probe == null) {
                continue;
            }
            Candidate candidate = new Candidate(template, probe);
            // 附魔书：同一附魔只保留等级最高的一本，更高等级替换先前的保留项（无视解锁费与价格）。
            Holder<Enchantment> bookEnchant = storedEnchantment(probe.getResult());
            if (bookEnchant != null) {
                Candidate previous = bestBooks.get(bookEnchant);
                if (previous != null && enchantLevelOf(previous.probe.getResult(), bookEnchant) >= enchantLevelOf(probe.getResult(), bookEnchant)) {
                    continue;
                }
                bestBooks.put(bookEnchant, candidate);
                if (previous != null) {
                    removeCandidate(byListing, kept, previous);
                }
            }
            // 完全相同的商品副本：保留先出现的（更低等级组、更低解锁费），后到的直接丢弃。
            TradeIdentity identity = TradeIdentity.of(probe);
            if (byListing.containsKey(identity)) {
                continue;
            }
            byListing.put(identity, candidate);
            kept.add(candidate);
        }
        List<ExpandedTradeTemplate> out = new ArrayList<>(kept.size());
        int tradeId = 1;
        for (Candidate candidate : kept) {
            ExpandedTradeTemplate template = candidate.template();
            out.add(new ExpandedTradeTemplate(
                    tradeId++,
                    template.requiredLevel,
                    template.unlockCostLevels,
                    template.trade,
                    template.tradeSetKey,
                    template.tradeKey,
                    template.variantKey,
                    template.variantOrdinal,
                    template.pins,
                    template.worldStateRandom
            ));
        }
        return out;
    }

    private static void removeCandidate(
            Map<TradeIdentity, Candidate> byListing,
            List<Candidate> kept,
            Candidate candidate
    ) {
        byListing.values().removeIf(candidate::equals);
        kept.remove(candidate);
    }

    /** 若产出是恰好带一种附魔的附魔书，返回该附魔；否则返回 null。 */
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
        Integer level = stored.getLevel(enchantment);
        return level != null ? level : -1;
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
     * Player-facing listing identity: identical output plus identical cost item kinds means the same
     * product, which must be listed only once. Costs compare item type only — price counts are re-rolled
     * per session by vanilla demand and do not make two listings different products. Sell trades are
     * distinguished by their output (what the player receives), so a different output keeps them separate.
     */
    private record TradeIdentity(ItemStack result, Item costA, Item costB) {
        static TradeIdentity of(MerchantOffer offer) {
            Item costB = offer.getItemCostB().map(cost -> cost.itemStack().getItem()).orElse(Items.AIR);
            return new TradeIdentity(offer.getResult(), offer.getItemCostA().itemStack().getItem(), costB);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            return obj instanceof TradeIdentity other
                    && ItemStack.matches(this.result, other.result)
                    && this.costA == other.costA
                    && this.costB == other.costB;
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.result, this.costA, this.costB);
        }
    }
}
