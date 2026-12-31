package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import com.example.villagerfulltrades.server.VftTradeService;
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
    private static final ConfigurationTask.Type HANDSHAKE_TASK =
            new ConfigurationTask.Type(VillagerFullTrades.MOD_ID + ":handshake");

    private VftNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.clientboundConfiguration().register(HandshakeRequestPayload.TYPE, HandshakeRequestPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(HandshakeResponsePayload.TYPE, HandshakeResponsePayload.STREAM_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(SyncTradesHeaderPayload.TYPE, SyncTradesHeaderPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncTradesChunkPayload.TYPE, SyncTradesChunkPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TradeFeedbackPayload.TYPE, TradeFeedbackPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TradeSelectionPayload.TYPE, TradeSelectionPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncVillagerProgressPayload.TYPE, SyncVillagerProgressPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PurchaseNoticePayload.TYPE, PurchaseNoticePayload.STREAM_CODEC);

        PayloadTypeRegistry.serverboundPlay().register(SelectTradePayload.TYPE, SelectTradePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExecuteBatchPayload.TYPE, ExecuteBatchPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TakeResultPayload.TYPE, TakeResultPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UnlockTradePayload.TYPE, UnlockTradePayload.STREAM_CODEC);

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
            ServerConfigurationPacketListenerImpl listener = context.packetListener();
            if (payload.protocolVersion() != PROTOCOL_VERSION) {
                listener.disconnect(Component.literal(REJECT_VERSION));
                return;
            }
            if (!listener.isAcceptingMessages()) {
                return;
            }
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
        private int ticks;

        private HandshakeTask(ServerConfigurationPacketListenerImpl listener) {
            this.listener = listener;
        }

        @Override
        public void start(Consumer<Packet<?>> sender) {
            ServerConfigurationNetworking.send(this.listener, new HandshakeRequestPayload(PROTOCOL_VERSION));
        }

        @Override
        public boolean tick() {
            this.ticks++;
            if (this.ticks >= TIMEOUT_TICKS) {
                this.listener.disconnect(Component.literal(REJECT_MISSING));
                return true;
            }
            return false;
        }

        @Override
        public Type type() {
            return HANDSHAKE_TASK;
        }
    }
}
