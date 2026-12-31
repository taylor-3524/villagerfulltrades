package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TradeFeedbackPayload(String message) implements CustomPacketPayload {
    public static final Type<TradeFeedbackPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "trade_feedback"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TradeFeedbackPayload> STREAM_CODEC =
            CustomPacketPayload.codec(TradeFeedbackPayload::write, TradeFeedbackPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(this.message, 32767);
    }

    private static TradeFeedbackPayload read(RegistryFriendlyByteBuf buf) {
        return new TradeFeedbackPayload(buf.readUtf(32767));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
