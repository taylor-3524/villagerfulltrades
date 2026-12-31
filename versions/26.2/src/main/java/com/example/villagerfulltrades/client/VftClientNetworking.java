package com.example.villagerfulltrades.client;

import com.example.villagerfulltrades.menu.CustomMerchantMenu;
import com.example.villagerfulltrades.net.HandshakeRequestPayload;
import com.example.villagerfulltrades.net.HandshakeResponsePayload;
import com.example.villagerfulltrades.net.PurchaseNoticePayload;
import com.example.villagerfulltrades.net.SyncTradesChunkPayload;
import com.example.villagerfulltrades.net.SyncTradesHeaderPayload;
import com.example.villagerfulltrades.net.SyncVillagerProgressPayload;
import com.example.villagerfulltrades.net.TradeFeedbackPayload;
import com.example.villagerfulltrades.net.TradeSelectionPayload;
import com.example.villagerfulltrades.net.VftNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

public final class VftClientNetworking {
    private VftClientNetworking() {
    }

    public static void init() {
        ClientConfigurationNetworking.registerGlobalReceiver(HandshakeRequestPayload.TYPE, (payload, context) -> {
            if (ClientConfigurationNetworking.canSend(HandshakeResponsePayload.TYPE)) {
                ClientConfigurationNetworking.send(new HandshakeResponsePayload(VftNetworking.PROTOCOL_VERSION));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(SyncTradesHeaderPayload.TYPE, (payload, context) -> {
            if (isTradeScreenFor(payload.entityId())) {
                ClientTradeSync.INSTANCE.onHeader(payload);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(SyncTradesChunkPayload.TYPE, (payload, context) -> {
            if (isTradeScreenFor(payload.entityId())) {
                ClientTradeSync.INSTANCE.onChunk(payload);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(TradeSelectionPayload.TYPE, (payload, context) -> {
            if (isTradeScreenFor(payload.entityId())) {
                ClientTradeSync.INSTANCE.onSelection(payload);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(SyncVillagerProgressPayload.TYPE, (payload, context) -> {
            if (isTradeScreenFor(payload.entityId())) {
                ClientTradeSync.INSTANCE.onProgress(payload);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(PurchaseNoticePayload.TYPE, (payload, context) -> {
            if (isTradeScreenFor(payload.entityId())) {
                ClientTradeSync.INSTANCE.onPurchaseNotice(payload);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(TradeFeedbackPayload.TYPE, (payload, context) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.player.containerMenu instanceof CustomMerchantMenu) {
                ClientTradeSync.INSTANCE.onFeedback(payload.message());
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientTradeSync.INSTANCE.reset());
    }

    private static boolean isTradeScreenFor(int entityId) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null
                && minecraft.player.containerMenu instanceof CustomMerchantMenu menu
                && menu.vftEntityId() == entityId
                && minecraft.gui.screen() instanceof CustomMerchantScreen;
    }
}
