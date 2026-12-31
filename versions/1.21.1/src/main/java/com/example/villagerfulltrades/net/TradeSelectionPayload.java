package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server-authoritative selection state (tradeId -1 = no selection). Sent after sync and on selection changes.
 */
public record TradeSelectionPayload(int entityId, int tradeId) implements CustomPacketPayload {
    public static final Type<TradeSelectionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "trade_selection"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TradeSelectionPayload> STREAM_CODEC =
            CustomPacketPayload.codec(TradeSelectionPayload::write, TradeSelectionPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.tradeId);
    }

    private static TradeSelectionPayload read(RegistryFriendlyByteBuf buf) {
        return new TradeSelectionPayload(buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
