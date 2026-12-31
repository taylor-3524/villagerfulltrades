package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record HandshakeResponsePayload(int protocolVersion) implements CustomPacketPayload {
    public static final Type<HandshakeResponsePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "handshake_response"));
    public static final StreamCodec<ByteBuf, HandshakeResponsePayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(HandshakeResponsePayload::new, HandshakeResponsePayload::protocolVersion);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
