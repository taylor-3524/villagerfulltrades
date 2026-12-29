package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record TakeResultPayload(int entityId, int tradeId, int delivery) implements CustomPacketPayload {
    public static final int TO_CURSOR = 0;
    public static final int TO_INVENTORY = 1;
    /** "确认购买" button: deliver to inventory and clear the result preview afterwards. */
    public static final int CONFIRM_PURCHASE = 2;

    public static final Type<TakeResultPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "take_result"));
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
