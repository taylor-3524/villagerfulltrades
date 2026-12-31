package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Villager current level and experience progress within that level, shown in the trade area.
 * For wandering traders {@code wandering} is true and the numeric fields are zero.
 */
public record SyncVillagerProgressPayload(
        int entityId,
        boolean wandering,
        int level,
        int xp,
        int xpSpan
) implements CustomPacketPayload {
    public static final Type<SyncVillagerProgressPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "sync_progress"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SyncVillagerProgressPayload> STREAM_CODEC =
            CustomPacketPayload.codec(SyncVillagerProgressPayload::write, SyncVillagerProgressPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeBoolean(this.wandering);
        buf.writeVarInt(this.level);
        buf.writeVarInt(this.xp);
        buf.writeVarInt(this.xpSpan);
    }

    private static SyncVillagerProgressPayload read(RegistryFriendlyByteBuf buf) {
        return new SyncVillagerProgressPayload(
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
