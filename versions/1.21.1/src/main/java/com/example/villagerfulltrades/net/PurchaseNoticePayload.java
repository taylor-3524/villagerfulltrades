package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Green notice shown in the trade area after a successful purchase:
 * "{item}已自动放入背包[ xN]" where {@code total} is the accumulated item count of consecutive
 * purchases of the same item. The item name is localized on the client.
 */
public record PurchaseNoticePayload(int entityId, ItemStack item, int total) implements CustomPacketPayload {
    public static final Type<PurchaseNoticePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "purchase_notice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PurchaseNoticePayload> STREAM_CODEC =
            CustomPacketPayload.codec(PurchaseNoticePayload::write, PurchaseNoticePayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, this.item);
        buf.writeVarInt(this.total);
    }

    private static PurchaseNoticePayload read(RegistryFriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        ItemStack item = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        int total = buf.readVarInt();
        return new PurchaseNoticePayload(entityId, item, total);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
