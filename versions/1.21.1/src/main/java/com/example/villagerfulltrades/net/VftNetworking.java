package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import com.example.villagerfulltrades.server.VftTradeService;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * Payload registration, mandatory configuration-phase handshake and server play handlers.
 */
public final class VftNetworking {
    public static final int PROTOCOL_VERSION = 6;
    public static final String REJECT_MISSING = "本服务器要求安装 Villager Full Trades 模组";
    public static final String REJECT_VERSION = "本服务器要求安装 Villager Full Trades 模组（版本不一致）";
    private static final Set<ServerConfigurationPacketListenerImpl> COMPLETED_LISTENERS = ConcurrentHashMap.newKeySet();
    private static final ConfigurationTask.Type HANDSHAKE_TASK =
            new ConfigurationTask.Type(VillagerFullTrades.MOD_ID + ":handshake");

    private VftNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.configurationS2C().register(HandshakeRequestPayload.TYPE, HandshakeRequestPayload.STREAM_CODEC);
        PayloadTypeRegistry.configurationC2S().register(HandshakeResponsePayload.TYPE, HandshakeResponsePayload.STREAM_CODEC);

        PayloadTypeRegistry.playS2C().register(SyncTradesHeaderPayload.TYPE, SyncTradesHeaderPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(SyncTradesChunkPayload.TYPE, SyncTradesChunkPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(TradeFeedbackPayload.TYPE, TradeFeedbackPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(TradeSelectionPayload.TYPE, TradeSelectionPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(SyncVillagerProgressPayload.TYPE, SyncVillagerProgressPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(PurchaseNoticePayload.TYPE, PurchaseNoticePayload.STREAM_CODEC);

        PayloadTypeRegistry.playC2S().register(SelectTradePayload.TYPE, SelectTradePayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(ExecuteBatchPayload.TYPE, ExecuteBatchPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(TakeResultPayload.TYPE, TakeResultPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(UnlockTradePayload.TYPE, UnlockTradePayload.STREAM_CODEC);

        ServerConfigurationConnectionEvents.CONFIGURE.register(VftNetworking::onConfigure);
        ServerConfigurationNetworking.registerGlobalReceiver(HandshakeResponsePayload.TYPE, VftNetworking::onHandshakeResponse);

        ServerPlayNetworking.registerGlobalReceiver(SelectTradePayload.TYPE, (payload, context) ->
                VftTradeService.handleSelectTrade(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(UnlockTradePayload.TYPE, (payload, context) ->
                VftTradeService.handleUnlockTrade(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(TakeResultPayload.TYPE, (payload, context) ->
                VftTradeService.handleTakeResult(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(ExecuteBatchPayload.TYPE, (payload, context) ->
                VftTradeService.handleExecuteBatch(context.player(), payload));
    }

    private static void onConfigure(ServerConfigurationPacketListenerImpl listener, MinecraftServer server) {
        if (!ServerConfigurationNetworking.canSend(listener, HandshakeRequestPayload.TYPE)) {
            listener.disconnect(Component.literal(REJECT_MISSING));
            return;
        }
        listener.addTask(new HandshakeTask(listener));
    }

    private static void onHandshakeResponse(HandshakeResponsePayload payload, ServerConfigurationNetworking.Context context) {
        context.server().execute(() -> {
            ServerConfigurationPacketListenerImpl listener = context.networkHandler();
            if (payload.protocolVersion() != PROTOCOL_VERSION) {
                listener.disconnect(Component.literal(REJECT_VERSION));
                return;
            }
            if (!listener.isAcceptingMessages()) {
                return;
            }
            COMPLETED_LISTENERS.add(listener);
            try {
                listener.completeTask(HANDSHAKE_TASK);
            } catch (IllegalStateException ignored) {
                // Duplicate response or task already finished.
            }
        });
    }

    private static final class HandshakeTask implements ConfigurationTask {
        private static final int TIMEOUT_TICKS = 200;
        private final ServerConfigurationPacketListenerImpl listener;

        private HandshakeTask(ServerConfigurationPacketListenerImpl listener) {
            this.listener = listener;
        }

        @Override
        public void start(Consumer<Packet<?>> sender) {
            ServerConfigurationNetworking.send(this.listener, new HandshakeRequestPayload(PROTOCOL_VERSION));
            CompletableFuture.delayedExecutor(TIMEOUT_TICKS * 50L, TimeUnit.MILLISECONDS).execute(() -> {
                boolean completed = COMPLETED_LISTENERS.remove(this.listener);
                if (!completed && this.listener.isAcceptingMessages()) {
                    this.listener.disconnect(Component.literal(REJECT_MISSING));
                }
            });
        }

        @Override
        public Type type() {
            return HANDSHAKE_TASK;
        }
    }
}
