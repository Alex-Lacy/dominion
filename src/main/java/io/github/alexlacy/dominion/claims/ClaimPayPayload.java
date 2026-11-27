package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client to server: pay for this cell from the claim table screen. */
public record ClaimPayPayload(int cellX, int cellZ) implements CustomPacketPayload {
    public static final Type<ClaimPayPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "claim_pay"));
    public static final StreamCodec<FriendlyByteBuf, ClaimPayPayload> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeVarInt(p.cellX).writeVarInt(p.cellZ),
            buf -> new ClaimPayPayload(buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
