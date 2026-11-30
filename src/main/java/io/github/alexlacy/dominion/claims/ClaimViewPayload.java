package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client to server: show the claim map centred on this cell (panning), keeping this cell selected, this many cells each way (zoom). */
public record ClaimViewPayload(int centreX, int centreZ, int selX, int selZ, int radius) implements CustomPacketPayload {
    public static final Type<ClaimViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "claim_view"));
    public static final StreamCodec<FriendlyByteBuf, ClaimViewPayload> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeVarInt(p.centreX).writeVarInt(p.centreZ).writeVarInt(p.selX).writeVarInt(p.selZ).writeVarInt(p.radius),
            buf -> new ClaimViewPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
