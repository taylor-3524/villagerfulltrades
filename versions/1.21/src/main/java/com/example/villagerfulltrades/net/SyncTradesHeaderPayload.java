package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SyncTradesHeaderPayload(
        int entityId,
        int syncId,
        boolean legacy,
        int currentLevel,
        int totalCount,
        int totalChunks
) implements CustomPacketPayload {
    public static final Type<SyncTradesHeaderPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "sync_header"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SyncTradesHeaderPayload> STREAM_CODEC =
            CustomPacketPayload.codec(SyncTradesHeaderPayload::write, SyncTradesHeaderPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.syncId);
        buf.writeBoolean(this.legacy);
        buf.writeVarInt(this.currentLevel);
        buf.writeVarInt(this.totalCount);
        buf.writeVarInt(this.totalChunks);
    }

    private static SyncTradesHeaderPayload read(RegistryFriendlyByteBuf buf) {
        return new SyncTradesHeaderPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
