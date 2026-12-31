package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TakeResultPayload(int entityId, int tradeId, int delivery) implements CustomPacketPayload {
    /** "确认购买" button or direct take from the result slot. */
    public static final int CONFIRM_PURCHASE = 2;

    public static final Type<TakeResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "take_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TakeResultPayload> STREAM_CODEC =
            CustomPacketPayload.codec(TakeResultPayload::write, TakeResultPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.tradeId);
        buf.writeVarInt(this.delivery);
    }

    private static TakeResultPayload read(RegistryFriendlyByteBuf buf) {
        return new TakeResultPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
