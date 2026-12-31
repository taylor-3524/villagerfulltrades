package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record UnlockTradePayload(int entityId, int tradeId) implements CustomPacketPayload {
    public static final Type<UnlockTradePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "unlock_trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UnlockTradePayload> STREAM_CODEC =
            CustomPacketPayload.codec(UnlockTradePayload::write, UnlockTradePayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.tradeId);
    }

    private static UnlockTradePayload read(RegistryFriendlyByteBuf buf) {
        return new UnlockTradePayload(buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
