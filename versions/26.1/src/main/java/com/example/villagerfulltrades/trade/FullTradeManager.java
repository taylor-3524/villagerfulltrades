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
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.TradeSets;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * Server-side FULL mode logic for Minecraft 26.1 / 26.2, whose data-driven trades still roll all random
 * identity choices inside {@link VillagerTrade#getOffer(LootContext)}. Every trade of every profession level
 * (and every wandering-trader trade set) is sampled with a deterministic random source; each distinct
 * player-visible identity becomes one independent trade template. De-duplication follows the same rules as
 * the 26.3 build (identical output + payment item kinds once, highest enchanted-book level per enchantment).
 */
public final class FullTradeManager {
    public static final int UNLOCK_COST_PER_LEVEL = 5;

    private static final int SAMPLE_MIN = 250;
    private static final int SAMPLE_MAX = 8000;
    private static final int SAMPLE_PATIENCE = 1300;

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

    public static void onEntityLoad(AbstractVillager entity, ServerLevel level) {
        initializeFresh(entity, level);
    }

    private static void initializeFresh(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (data.mode != VillagerVftData.MODE_UNMARKED) {
            return;
        }
        if (!(entity instanceof Villager) && !(entity instanceof WanderingTrader)) {
            return;
        }
        // Mark freshly spawned villagers FULL immediately, even while jobless: otherwise a jobless
        // fresh villager saved to disk would lose its marker and later turn LEGACY when employed.
        data.mode = VillagerVftData.MODE_FULL;
        buildFull(entity, level);
    }

    private static boolean isUnemployed(Villager villager) {
        return villager.getVillagerData().profession().unwrapKey()
                .map(key -> key.equals(VillagerProfession.NONE) || key.equals(VillagerProfession.NITWIT))
                .orElse(false);
    }

    public static boolean handleUpdateTrades(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (data.mode == VillagerVftData.MODE_FULL) {
            if (!data.initialized || data.fullTrades == null) {
                buildFull(entity, level);
            } else {
                onReentry(entity, level);
            }
            return true;
        }
        // All tradable villagers use FULL, regardless of when the entity was created.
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
    // Pool building
    // ------------------------------------------------------------------

    public static void buildFull(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        List<ExpandedTradeTemplate> candidates = new ArrayList<>();
        long seed = 0x2612F7L;
        if (entity instanceof Villager villager) {
            VillagerProfession profession = villager.getVillagerData().profession().value();
            for (int lvl = 1; lvl <= 5; lvl++) {
                ResourceKey<TradeSet> setKey = profession.getTrades(lvl);
                if (setKey == null) {
                    continue;
                }
                appendSet(entity, level, setKey, lvl, UNLOCK_COST_PER_LEVEL * lvl, candidates, seed + lvl * 131L);
            }
        } else if (entity instanceof WanderingTrader) {
            appendSet(entity, level, TradeSets.WANDERING_TRADER_BUYING, 1, 0, candidates, seed + 1);
            appendSet(entity, level, TradeSets.WANDERING_TRADER_UNCOMMON, 1, 0, candidates, seed + 2);
            appendSet(entity, level, TradeSets.WANDERING_TRADER_COMMON, 1, 0, candidates, seed + 3);
        }
        data.fullTrades = dedupeCandidates(candidates);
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
            List<ExpandedTradeTemplate> pool,
            long seed
    ) {
        Optional<TradeSet> setOptional = level.registryAccess().lookupOrThrow(Registries.TRADE_SET).getOptional(setKey);
        if (setOptional.isEmpty()) {
            VillagerFullTrades.LOGGER.warn("交易集缺失：tradeSet={}", setKey.identifier());
            return;
        }
        TradeSet tradeSet = setOptional.get();
        int tradeIndex = 0;
        for (Holder<VillagerTrade> holder : tradeSet.getTrades()) {
            long tradeSeed = seed * 0x9E3779B97F4A7C15L + tradeIndex++;
            appendSampledTrade(entity, level, holder.value(), requiredLevel, unlockCost, pool, tradeSeed);
        }
    }

    private static void appendSampledTrade(
            AbstractVillager entity,
            ServerLevel level,
            VillagerTrade trade,
            int requiredLevel,
            int unlockCost,
            List<ExpandedTradeTemplate> pool,
            long seed
    ) {
        RandomSource random = RandomSource.create(seed);
        LinkedHashMap<OfferKey, MerchantOffer> distinct = new LinkedHashMap<>();
        int stale = 0;
        int samples = 0;
        while (samples < SAMPLE_MAX) {
            MerchantOffer offer;
            try {
                LootParams params = new LootParams.Builder(level)
                        .withParameter(LootContextParams.ORIGIN, entity.position())
                        .withParameter(LootContextParams.THIS_ENTITY, entity)
                        .create(LootContextParamSets.VILLAGER_TRADE);
                LootContext context = new LootContext.Builder(params)
                        .withOptionalRandomSource(random)
                        .create(Optional.empty());
                offer = trade.getOffer(context);
            } catch (RuntimeException e) {
                VillagerFullTrades.LOGGER.warn("交易模板采样失败：{}", trade, e);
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
            pool.add(new ExpandedTradeTemplate(0, requiredLevel, unlockCost, offer, "sampled:" + ordinal++));
        }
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

    public static void prepareForOpen(AbstractVillager entity, ServerLevel level) {
        VillagerVftData data = data(entity);
        if (!data.isFull()) {
            // Every tradable villager uses FULL, including entities from worlds created before the mod.
            data.mode = VillagerVftData.MODE_FULL;
            data.resetFullState();
            data.legacyTradeIds.clear();
            ((VftVillagerAccess) entity).vftSetOffersRaw(null);
        }
        if (!data.initialized || data.fullTrades == null) {
            buildFull(entity, level);
            return;
        }
        absorbStates(entity);
        ensureVisibleOffers(entity, level, true);
    }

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
    // Persistence (ValueInput / ValueOutput)
    // ------------------------------------------------------------------

    public static void onLoaded(AbstractVillager entity, ValueInput input) {
        VillagerVftData data = data(entity);
        int savedMode = input.getIntOr("VFTMode", 0);
        data.loadedFromDisk = VftLoadContext.isLoadingFromDisk();
        data.initialized = false;
        data.batchInProgress = false;
        data.fullTrades = null;
        data.templatesById.clear();
        data.states.clear();
        data.unlocks.clear();
        data.legacyTradeIds.clear();
        data.nextLegacyTradeId = 1;
        if (savedMode == VillagerVftData.MODE_FULL) {
            readStates(input, data);
            readUnlocks(input, data);
        }
        // Old-save and legacy entities are upgraded to FULL as well.
        data.mode = VillagerVftData.MODE_FULL;
        ((VftVillagerAccess) entity).vftSetOffersRaw(null);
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
