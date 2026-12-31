package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SelectTradePayload(int entityId, int tradeId, int mode) implements CustomPacketPayload {
    public static final int SINGLE_FILL = 0;
    public static final int SHIFT_MAX_FILL = 1;

    public static final Type<SelectTradePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "select_trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SelectTradePayload> STREAM_CODEC =
            CustomPacketPayload.codec(SelectTradePayload::write, SelectTradePayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.tradeId);
        buf.writeVarInt(this.mode);
    }

    private static SelectTradePayload read(RegistryFriendlyByteBuf buf) {
        return new SelectTradePayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
