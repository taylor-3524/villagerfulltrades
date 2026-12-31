package com.example.villagerfulltrades.server;

import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.menu.VftMenuProvider;
import com.example.villagerfulltrades.net.ExecuteBatchPayload;
import com.example.villagerfulltrades.net.PurchaseNoticePayload;
import com.example.villagerfulltrades.net.SelectTradePayload;
import com.example.villagerfulltrades.net.SyncTradesChunkPayload;
import com.example.villagerfulltrades.net.SyncTradesHeaderPayload;
import com.example.villagerfulltrades.net.SyncVillagerProgressPayload;
import com.example.villagerfulltrades.net.TakeResultPayload;
import com.example.villagerfulltrades.net.TradeEntry;
import com.example.villagerfulltrades.net.TradeFeedbackPayload;
import com.example.villagerfulltrades.net.TradeSelectionPayload;
import com.example.villagerfulltrades.net.UnlockTradePayload;
import com.example.villagerfulltrades.trade.ExpandedTradeTemplate;
import com.example.villagerfulltrades.trade.FullTradeManager;
import com.example.villagerfulltrades.trade.VftOfferAccess;
import com.example.villagerfulltrades.trade.VftVillagerInvoker;
import com.example.villagerfulltrades.trade.VftVillagerAccess;
import com.example.villagerfulltrades.trade.VillagerVftData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jspecify.annotations.Nullable;

/**
 * Server-authoritative trade operations: sync, selection, unlocking, single/batch execution.
 */
public final class VftTradeService {
    private VftTradeService() {
    }

    private record Resolved(
            MerchantOffer offer,
            @Nullable ExpandedTradeTemplate template,
            int requiredLevel,
            int unlockCostLevels,
            boolean unlocked,
            boolean soldOut
    ) {
    }

    // ------------------------------------------------------------------
    // Opening / syncing
    // ------------------------------------------------------------------

    public static void openTradingScreen(ServerPlayer player, AbstractVillager villager, Component title) {
        if (!(villager.level() instanceof ServerLevel level)) {
            return;
        }
        MerchantOffers offers = villager.getOffers();
        if (FullTradeManager.data(villager).isFull()) {
            FullTradeManager.prepareForOpen(villager, level);
            offers = villager.getOffers();
        }
        if (offers.isEmpty()) {
            villager.setTradingPlayer(null);
            return;
        }
        OptionalInt id = player.openMenu(new VftMenuProvider(villager));
        if (id.isPresent() && player.containerMenu instanceof CustomMerchantMenu menu) {
            menu.vftSetSelectedTradeId(-1);
            resync(player, menu);
        }
    }

    public static void onVanillaOfferRefresh(ServerPlayer player, CustomMerchantMenu menu) {
        if (player.containerMenu != menu) {
            return;
        }
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null) {
            return;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (data.batchInProgress) {
            return;
        }
        if (data.isFull()) {
            FullTradeManager.absorbStates(villager);
        }
        resync(player, menu);
    }

    public static void onEntityRemoved(AbstractVillager villager) {
        if (villager.level().isClientSide()) {
            return;
        }
        if (villager.getTradingPlayer() instanceof ServerPlayer serverPlayer
                && serverPlayer.containerMenu instanceof CustomMerchantMenu menu
                && menu.vftMerchant() == villager) {
            serverPlayer.closeContainer();
        }
        villager.setTradingPlayer(null);
    }

    public static void resync(ServerPlayer player, CustomMerchantMenu menu) {
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null || player.containerMenu != menu) {
            return;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (data.isFull()) {
            FullTradeManager.absorbStates(villager);
        }
        List<TradeEntry> entries = buildEntries(player, villager);
        int selected = menu.vftSelectedTradeId();
        if (selected != -1 && findEntry(entries, selected) == null) {
            menu.vftSetSelectedTradeId(-1);
        }
        int syncId = menu.vftNextSyncId();
        int total = entries.size();
        int max = SyncTradesChunkPayload.MAX_ENTRIES;
        int chunks = (total + max - 1) / max;
        ServerPlayNetworking.send(player, new SyncTradesHeaderPayload(
                menu.vftEntityId(), syncId, data.isLegacy(), FullTradeManager.currentLevel(villager), total, chunks
        ));
        for (int chunk = 0; chunk < chunks; chunk++) {
            int from = chunk * max;
            int to = Math.min(total, from + max);
            ServerPlayNetworking.send(player, new SyncTradesChunkPayload(
                    menu.vftEntityId(), syncId, chunk, new ArrayList<>(entries.subList(from, to))
            ));
        }
        ServerPlayNetworking.send(player, new TradeSelectionPayload(menu.vftEntityId(), menu.vftSelectedTradeId()));
        sendProgress(player, villager);
        refreshPreview(player, menu);
        menu.broadcastChanges();
    }

    private static void sendProgress(ServerPlayer player, AbstractVillager villager) {
        if (villager instanceof Villager villagerEntity) {
            int level = Math.max(1, villagerEntity.getVillagerData().level());
            int xp = Math.max(0, villagerEntity.getVillagerXp());
            int xpInto = 0;
            int xpSpan = 0;
            if (VillagerData.canLevelUp(level)) {
                int min = VillagerData.getMinXpPerLevel(level);
                int max = VillagerData.getMaxXpPerLevel(level);
                xpSpan = Math.max(0, max - min);
                xpInto = Math.max(0, Math.min(xpSpan, xp - min));
            }
            ServerPlayNetworking.send(player, new SyncVillagerProgressPayload(
                    villager.getId(), false, level, xpInto, xpSpan
            ));
        } else {
            ServerPlayNetworking.send(player, new SyncVillagerProgressPayload(
                    villager.getId(), true, 0, 0, 0
            ));
        }
    }

    private static @Nullable TradeEntry findEntry(List<TradeEntry> entries, int tradeId) {
        for (TradeEntry entry : entries) {
            if (entry.tradeId() == tradeId) {
                return entry;
            }
        }
        return null;
    }

    private static List<TradeEntry> buildEntries(ServerPlayer player, AbstractVillager villager) {
        VillagerVftData data = FullTradeManager.data(villager);
        List<TradeEntry> entries = new ArrayList<>();
        MerchantOffers offers = villager.getOffers();
        if (data.isFull()) {
            int currentLevel = FullTradeManager.currentLevel(villager);
            for (MerchantOffer offer : offers) {
                int tradeId = ((VftOfferAccess) offer).vftTradeId();
                ExpandedTradeTemplate template = FullTradeManager.template(villager, tradeId);
                if (template == null || template.requiredLevel > currentLevel) {
                    continue;
                }
                int unlockCost = template.unlockCostLevels;
                boolean unlocked = unlockCost <= 0 || FullTradeManager.isUnlocked(villager, template, player.getUUID());
                entries.add(new TradeEntry(
                        tradeId,
                        template.requiredLevel,
                        unlockCost,
                        unlocked,
                        offer.getResult().copy(),
                        offer.getCostA(),
                        offer.getCostB(),
                        offer.getXp(),
                        offer.isOutOfStock()
                ));
            }
        } else {
            for (MerchantOffer offer : offers) {
                int tradeId = data.legacyTradeId(offer);
                entries.add(new TradeEntry(
                        tradeId,
                        0,
                        0,
                        true,
                        offer.getResult().copy(),
                        offer.getCostA(),
                        offer.getCostB(),
                        offer.getXp(),
                        offer.isOutOfStock()
                ));
            }
        }
        // Already-unlocked trades come first; the relative order inside each group is preserved.
        entries.sort((a, b) -> Boolean.compare(b.unlocked(), a.unlocked()));
        return entries;
    }

    private static @Nullable Resolved resolve(ServerPlayer player, CustomMerchantMenu menu, int tradeId) {
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null) {
            return null;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (data.isFull()) {
            ExpandedTradeTemplate template = FullTradeManager.template(villager, tradeId);
            if (template == null || template.requiredLevel > FullTradeManager.currentLevel(villager)) {
                return null;
            }
            MerchantOffer offer = FullTradeManager.findFullOffer(villager, tradeId);
            if (offer == null) {
                return null;
            }
            boolean unlocked = FullTradeManager.isUnlocked(villager, template, player.getUUID());
            return new Resolved(offer, template, template.requiredLevel, template.unlockCostLevels, unlocked, offer.isOutOfStock());
        }
        if (data.isLegacy()) {
            for (MerchantOffer offer : villager.getOffers()) {
                Integer id = data.peekLegacyTradeId(offer);
                if (id != null && id == tradeId) {
                    return new Resolved(offer, null, 0, 0, true, offer.isOutOfStock());
                }
            }
        }
        return null;
    }

    /** Called from the menu whenever payment slots change so the result preview follows the staged payment. */
    public static void refreshPreviewFromSlots(ServerPlayer player, CustomMerchantMenu menu) {
        if (player.containerMenu != menu) {
            return;
        }
        refreshPreview(player, menu);
    }

    private static void refreshPreview(ServerPlayer player, CustomMerchantMenu menu) {
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null) {
            return;
        }
        int selected = menu.vftSelectedTradeId();
        ItemStack preview = ItemStack.EMPTY;
        if (selected != -1) {
            Resolved resolved = resolve(player, menu, selected);
            if (resolved == null) {
                menu.vftSetSelectedTradeId(-1);
            } else if (resolved.unlocked && !resolved.soldOut) {
                SimpleContainer tc = menu.vftTradeContainer();
                int sets = PaymentHelper.confirmableSets(resolved.offer, tc.getItem(0), tc.getItem(1));
                if (sets > 0) {
                    ItemStack result = resolved.offer.getResult();
                    preview = result.copyWithCount(sets * result.getCount());
                }
            }
        }
        ItemStack current = menu.vftTradeContainer().getItem(CustomMerchantMenu.PREVIEW_SLOT);
        if (current.getCount() == preview.getCount() && ItemStack.isSameItemSameComponents(current, preview)) {
            return;
        }
        menu.vftSetPreviewSyncing(true);
        try {
            menu.vftTradeContainer().setItem(CustomMerchantMenu.PREVIEW_SLOT, preview);
        } finally {
            menu.vftSetPreviewSyncing(false);
        }
    }

    private static boolean isActiveMenu(ServerPlayer player, CustomMerchantMenu menu, int entityId) {
        if (player.containerMenu != menu || menu.vftEntityId() != entityId) {
            return false;
        }
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null || villager.getId() != entityId) {
            return false;
        }
        if (!villager.isAlive() || villager.isRemoved()) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel) || villager.level() != player.level()) {
            return false;
        }
        return villager.stillValid(player);
    }

    private static void feedback(ServerPlayer player, String message) {
        ServerPlayNetworking.send(player, new TradeFeedbackPayload(message));
    }

    // ------------------------------------------------------------------
    // Selection / unlocking
    // ------------------------------------------------------------------

    public static void handleSelectTrade(ServerPlayer player, SelectTradePayload payload) {
        if (!(player.containerMenu instanceof CustomMerchantMenu menu)) {
            return;
        }
        if (!isActiveMenu(player, menu, payload.entityId())) {
            return;
        }
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null) {
            return;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (data.isFull()) {
            FullTradeManager.absorbStates(villager);
        }
        Resolved resolved = resolve(player, menu, payload.tradeId());
        if (resolved == null) {
            feedback(player, "请先解锁该交易");
            return;
        }
        if (!resolved.unlocked) {
            feedback(player, "请先解锁该交易");
            return;
        }
        if (resolved.soldOut) {
            feedback(player, "该交易已售罄");
            return;
        }
        MerchantOffer offer = resolved.offer;
        SimpleContainer tc = menu.vftTradeContainer();
        boolean shift = payload.mode() == SelectTradePayload.SHIFT_MAX_FILL;
        ItemStack s0 = tc.getItem(0);
        ItemStack s1 = tc.getItem(1);
        int stagedSets = PaymentHelper.setsInSlots(offer, s0, s1);
        if (!shift && menu.vftSelectedTradeId() == payload.tradeId() && stagedSets > 0) {
            // Repeated click on the same trade: stage one more payment set from the player inventory.
            if (stagedSets >= PaymentHelper.maxSetsByOutput(offer)) {
                feedback(player, offer.getResult().getMaxStackSize() <= 1
                        ? "该交易产出无法堆叠，一次只能购买 1 份"
                        : "确认购买数量已达上限");
                return;
            }
            if (stagedSets >= PaymentHelper.remainingSets(offer)) {
                feedback(player, "该交易剩余次数不足");
                return;
            }
            if (!PaymentHelper.canAddSetToSlots(offer, s0, s1)) {
                feedback(player, "确认购买数量已达上限");
                return;
            }
            if (!PaymentHelper.addOneSet(player, tc, offer)) {
                feedback(player, "支付物不足");
                return;
            }
            refreshPreview(player, menu);
            menu.broadcastChanges();
            return;
        }
        if (!PaymentHelper.canAffordOneSet(player, offer, tc)) {
            feedback(player, "支付物不足");
            return;
        }
        if (!PaymentHelper.returnSlotsToInventory(player, tc)) {
            feedback(player, "背包已满，无法切换交易");
            return;
        }
        boolean ok;
        if (shift) {
            ok = PaymentHelper.fillShiftMax(player, tc, offer, PaymentHelper.maxStagedSets(offer));
        } else {
            ok = PaymentHelper.fillSingle(player, tc, offer);
        }
        if (!ok) {
            feedback(player, "支付物不足");
            return;
        }
        menu.vftSetSelectedTradeId(payload.tradeId());
        ServerPlayNetworking.send(player, new TradeSelectionPayload(menu.vftEntityId(), payload.tradeId()));
        refreshPreview(player, menu);
        menu.broadcastChanges();
    }

    public static void handleUnlockTrade(ServerPlayer player, UnlockTradePayload payload) {
        if (!(player.containerMenu instanceof CustomMerchantMenu menu)) {
            return;
        }
        if (!isActiveMenu(player, menu, payload.entityId())) {
            return;
        }
        AbstractVillager villager = menu.vftMerchant();
        if (!(villager instanceof Villager)) {
            // Wandering traders and legacy entities never require or accept unlocking.
            return;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (!data.isFull()) {
            return;
        }
        FullTradeManager.absorbStates(villager);
        Resolved resolved = resolve(player, menu, payload.tradeId());
        if (resolved == null || resolved.template == null) {
            feedback(player, "请先解锁该交易");
            return;
        }
        ExpandedTradeTemplate template = resolved.template;
        if (template.requiredLevel > FullTradeManager.currentLevel(villager)) {
            feedback(player, "请先解锁该交易");
            return;
        }
        int cost = template.unlockCostLevels;
        if (cost <= 0) {
            menu.vftSetSelectedTradeId(payload.tradeId());
            resync(player, menu);
            return;
        }
        if (FullTradeManager.isUnlocked(villager, template, player.getUUID())) {
            // Idempotent repeat: never deduct again; just make sure it is selected and resync.
            menu.vftSetSelectedTradeId(payload.tradeId());
            resync(player, menu);
            return;
        }
        if (resolved.soldOut) {
            feedback(player, "该交易已售罄");
            return;
        }
        if (player.experienceLevel < cost) {
            feedback(player, String.format(
                    "等级不足：解锁需要 %d 级经验（当前 %d 级，还差 %d 级）",
                    cost, player.experienceLevel, cost - player.experienceLevel
            ));
            return;
        }
        player.giveExperienceLevels(-cost);
        FullTradeManager.addUnlock(villager, player.getUUID(), payload.tradeId());
        menu.vftSetSelectedTradeId(payload.tradeId());
        resync(player, menu);
    }

    // ------------------------------------------------------------------
    // Execution
    // ------------------------------------------------------------------

    public static void handleTakeResult(ServerPlayer player, TakeResultPayload payload) {
        if (!(player.containerMenu instanceof CustomMerchantMenu menu)) {
            return;
        }
        if (!isActiveMenu(player, menu, payload.entityId())) {
            return;
        }
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null) {
            return;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (data.isFull()) {
            FullTradeManager.absorbStates(villager);
        }
        Resolved resolved = resolve(player, menu, payload.tradeId());
        if (resolved == null) {
            feedback(player, "请先解锁该交易");
            return;
        }
        if (!resolved.unlocked) {
            feedback(player, "请先解锁该交易");
            return;
        }
        if (resolved.soldOut) {
            feedback(player, "该交易已售罄");
            return;
        }
        if (menu.vftSelectedTradeId() != payload.tradeId()) {
            feedback(player, "请先解锁该交易");
            return;
        }
        MerchantOffer offer = resolved.offer;
        SimpleContainer tc = menu.vftTradeContainer();
        PaymentHelper.PaymentCheck check = PaymentHelper.classify(offer, tc.getItem(0), tc.getItem(1));
        if (check == PaymentHelper.PaymentCheck.INSUFFICIENT) {
            feedback(player, "支付物不足");
            return;
        }
        if (check == PaymentHelper.PaymentCheck.MISMATCH) {
            feedback(player, "支付槽物品与当前交易不符");
            return;
        }
        // Both the "确认购买" button and taking directly from the result slot use the same behavior.
        handleConfirmPurchase(player, menu, villager, offer, tc);
    }

    /**
     * "确认购买" (and taking from the result slot): executes all payment sets staged in the payment slots at once,
     * then resets the trade area (clears selection, returns leftover payment and clears the result preview).
     */
    private static void handleConfirmPurchase(
            ServerPlayer player,
            CustomMerchantMenu menu,
            AbstractVillager villager,
            MerchantOffer offer,
            SimpleContainer tc
    ) {
        int sets = PaymentHelper.confirmableSets(offer, tc.getItem(0), tc.getItem(1));
        if (sets <= 0) {
            feedback(player, "支付物不足");
            return;
        }
        ItemStack result = offer.getResult();
        ItemStack combined = result.copyWithCount(sets * result.getCount());
        if (!PaymentHelper.canAddToInventory(player, combined)) {
            feedback(player, "背包已满");
            return;
        }
        int executed = executePurchaseSets(player, villager, offer, tc, sets);
        // Reset the trade area instead of preparing the next trade of the same item.
        menu.vftSetSelectedTradeId(-1);
        PaymentHelper.clearSlotsToInventory(player, tc);
        resync(player, menu);
        // Shows the green "已自动放入背包" notice (also replaces stale prompts such as "支付物不足").
        if (executed > 0) {
            sendPurchaseNotice(player, menu, result, executed * result.getCount());
        } else {
            feedback(player, "");
        }
    }

    /**
     * "持续购买": executes the currently staged payment sets into the backpack, then refills the payment slots
     * from the player inventory for the next purchase and keeps the trade selected.
     */
    public static void handleExecuteBatch(ServerPlayer player, ExecuteBatchPayload payload) {
        if (!(player.containerMenu instanceof CustomMerchantMenu menu)) {
            return;
        }
        if (!isActiveMenu(player, menu, payload.entityId())) {
            return;
        }
        AbstractVillager villager = menu.vftMerchant();
        if (villager == null) {
            return;
        }
        VillagerVftData data = FullTradeManager.data(villager);
        if (data.isFull()) {
            FullTradeManager.absorbStates(villager);
        }
        Resolved resolved = resolve(player, menu, payload.tradeId());
        if (resolved == null) {
            feedback(player, "请先解锁该交易");
            return;
        }
        if (!resolved.unlocked) {
            feedback(player, "请先解锁该交易");
            return;
        }
        if (resolved.soldOut) {
            feedback(player, "该交易已售罄");
            return;
        }
        if (menu.vftSelectedTradeId() != payload.tradeId()) {
            feedback(player, "请先解锁该交易");
            return;
        }
        MerchantOffer offer = resolved.offer;
        SimpleContainer tc = menu.vftTradeContainer();
        PaymentHelper.PaymentCheck check = PaymentHelper.classify(offer, tc.getItem(0), tc.getItem(1));
        if (check == PaymentHelper.PaymentCheck.INSUFFICIENT) {
            feedback(player, "支付物不足");
            return;
        }
        if (check == PaymentHelper.PaymentCheck.MISMATCH) {
            feedback(player, "支付槽物品与当前交易不符");
            return;
        }
        int sets = PaymentHelper.confirmableSets(offer, tc.getItem(0), tc.getItem(1));
        if (sets <= 0) {
            feedback(player, "支付物不足");
            return;
        }
        ItemStack result = offer.getResult();
        ItemStack combined = result.copyWithCount(sets * result.getCount());
        if (!PaymentHelper.canAddToInventory(player, combined)) {
            feedback(player, "背包已满");
            return;
        }
        int executed = executePurchaseSets(player, villager, offer, tc, sets);
        if (offer.isOutOfStock()) {
            // Stock exhausted: no further purchase is possible, return unused payment and prompt "已售罄".
            PaymentHelper.clearSlotsToInventory(player, tc);
            resync(player, menu);
            if (executed > 0) {
                sendPurchaseNotice(player, menu, result, executed * result.getCount());
            } else {
                feedback(player, "");
            }
            feedback(player, "该交易已售罄");
            return;
        }
        // Prepare the same number of sets from the player inventory for the next purchase.
        int nextSets = Math.min(executed, PaymentHelper.maxStagedSets(offer));
        PaymentHelper.fillToSets(player, tc, offer, nextSets);
        resync(player, menu);
        if (executed > 0) {
            sendPurchaseNotice(player, menu, result, executed * result.getCount());
        } else {
            feedback(player, "");
        }
    }

    /** Executes payment sets one by one, delivering each result to the player inventory and awarding trade xp. */
    private static int executePurchaseSets(
            ServerPlayer player,
            AbstractVillager villager,
            MerchantOffer offer,
            SimpleContainer tc,
            int sets
    ) {
        VillagerVftData data = FullTradeManager.data(villager);
        boolean previousBatch = data.batchInProgress;
        data.batchInProgress = true;
        int executed = 0;
        try {
            for (int i = 0; i < sets; i++) {
                if (!PaymentHelper.consumePayment(offer, tc)) {
                    break;
                }
                offer.increaseUses();
                ItemStack output = offer.getResult().copy();
                PaymentHelper.addToInventory(player, output);
                awardTrade(player, villager, offer, output);
                executed++;
            }
        } finally {
            data.batchInProgress = previousBatch;
        }
        return executed;
    }

    /**
     * Sends the green purchase notice. Consecutive purchases of the same item accumulate their obtained quantity
     * ("已自动放入背包 xN"); switching to another item restarts the count.
     */
    private static void sendPurchaseNotice(ServerPlayer player, CustomMerchantMenu menu, ItemStack result, int obtained) {
        if (obtained <= 0 || result.isEmpty()) {
            return;
        }
        ItemStack template = result.copyWithCount(1);
        int total = obtained;
        ItemStack last = menu.vftLastPurchaseItem();
        if (last != null && ItemStack.isSameItemSameComponents(last, template)) {
            total += menu.vftLastPurchaseTotal();
        }
        menu.vftSetLastPurchase(template, total);
        ServerPlayNetworking.send(player, new PurchaseNoticePayload(menu.vftEntityId(), template, total));
    }

    private static boolean awardTrade(ServerPlayer player, AbstractVillager villager, MerchantOffer offer, ItemStack result) {
        player.awardStat(Stats.TRADED_WITH_VILLAGER);
        CriteriaTriggers.TRADE.trigger(player, villager, result);
        playTradeSound(villager);
        if (villager instanceof Villager villagerEntity) {
            villagerEntity.setVillagerXp(villagerEntity.getVillagerXp() + offer.getXp());
            int level = villagerEntity.getVillagerData().level();
            if (VillagerData.canLevelUp(level) && villagerEntity.getVillagerXp() >= VillagerData.getMaxXpPerLevel(level)) {
                VillagerVftData data = FullTradeManager.data(villagerEntity);
                boolean previousBatch = data.batchInProgress;
                data.batchInProgress = true;
                try {
                    villagerEntity.setVillagerData(villagerEntity.getVillagerData().withLevel(level + 1));
                    if (villagerEntity.level() instanceof ServerLevel serverLevel) {
                        ((VftVillagerInvoker) villagerEntity).vftInvokeUpdateTrades(serverLevel);
                    }
                    villagerEntity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0));
                } finally {
                    data.batchInProgress = previousBatch;
                }
                return true;
            }
        }
        return false;
    }

    private static void playTradeSound(AbstractVillager villager) {
        if (villager.level() instanceof ServerLevel) {
            villager.level().playLocalSound(
                    villager.getX(), villager.getY(), villager.getZ(),
                    villager.getNotifyTradeSound(), SoundSource.NEUTRAL, 1.0F, 1.0F, false
            );
        }
    }
}
