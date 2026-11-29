package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client to server: OPEN_MAP opens the claims map where the player stands (inventory button); START picks a start cell. */
public record ClaimActionPayload(byte action, int cellX, int cellZ) implements CustomPacketPayload {
    public static final byte OPEN_MAP = 0, START = 1;
    public static final Type<ClaimActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "claim_action"));
    public static final StreamCodec<FriendlyByteBuf, ClaimActionPayload> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeByte(p.action).writeVarInt(p.cellX).writeVarInt(p.cellZ),
            buf -> new ClaimActionPayload(buf.readByte(), buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
