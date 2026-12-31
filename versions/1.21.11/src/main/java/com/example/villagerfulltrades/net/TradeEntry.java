package com.example.villagerfulltrades.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

/**
 * One trade entry sent to the client in a sync chunk.
 */
public record TradeEntry(
        int tradeId,
        int requiredLevel,
        int unlockCostLevels,
        boolean unlocked,
        ItemStack output,
        ItemStack costA,
        ItemStack costB,
        int xp,
        boolean soldOut
) {
    public static void write(RegistryFriendlyByteBuf buf, TradeEntry entry) {
        buf.writeVarInt(entry.tradeId);
        buf.writeVarInt(entry.requiredLevel);
        buf.writeVarInt(entry.unlockCostLevels);
        buf.writeBoolean(entry.unlocked);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, entry.output);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, entry.costA);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, entry.costB);
        buf.writeVarInt(entry.xp);
        buf.writeBoolean(entry.soldOut);
    }

    public static TradeEntry read(RegistryFriendlyByteBuf buf) {
        int tradeId = buf.readVarInt();
        int requiredLevel = buf.readVarInt();
        int unlockCost = buf.readVarInt();
        boolean unlocked = buf.readBoolean();
        ItemStack output = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        ItemStack costA = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        ItemStack costB = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        int xp = buf.readVarInt();
        boolean soldOut = buf.readBoolean();
        return new TradeEntry(tradeId, requiredLevel, unlockCost, unlocked, output, costA, costB, xp, soldOut);
    }
}
