package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SyncTradesChunkPayload(
        int entityId,
        int syncId,
        int chunkIndex,
        List<TradeEntry> entries
) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 32;
    public static final Type<SyncTradesChunkPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "sync_chunk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SyncTradesChunkPayload> STREAM_CODEC =
            CustomPacketPayload.codec(SyncTradesChunkPayload::write, SyncTradesChunkPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.syncId);
        buf.writeVarInt(this.chunkIndex);
        buf.writeVarInt(this.entries.size());
        for (TradeEntry entry : this.entries) {
            TradeEntry.write(buf, entry);
        }
    }

    private static SyncTradesChunkPayload read(RegistryFriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        int syncId = buf.readVarInt();
        int chunkIndex = buf.readVarInt();
        int size = buf.readVarInt();
        List<TradeEntry> entries = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            entries.add(TradeEntry.read(buf));
        }
        return new SyncTradesChunkPayload(entityId, syncId, chunkIndex, entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
