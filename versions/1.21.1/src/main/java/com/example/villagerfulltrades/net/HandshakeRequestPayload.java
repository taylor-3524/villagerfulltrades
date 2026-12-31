package com.example.villagerfulltrades.net;

import com.example.villagerfulltrades.VillagerFullTrades;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record HandshakeRequestPayload(int protocolVersion) implements CustomPacketPayload {
    public static final Type<HandshakeRequestPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(VillagerFullTrades.MOD_ID, "handshake_request"));
    public static final StreamCodec<ByteBuf, HandshakeRequestPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(HandshakeRequestPayload::new, HandshakeRequestPayload::protocolVersion);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
