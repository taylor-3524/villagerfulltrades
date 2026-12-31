package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ExecuteBatchPayload(int entityId, int tradeId) implements CustomPacketPayload {
    public static final Type<ExecuteBatchPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "execute_batch"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExecuteBatchPayload> STREAM_CODEC =
            CustomPacketPayload.codec(ExecuteBatchPayload::write, ExecuteBatchPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.tradeId);
    }

    private static ExecuteBatchPayload read(RegistryFriendlyByteBuf buf) {
        return new ExecuteBatchPayload(buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
