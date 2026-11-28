package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client to server: open the deed tray of the claim table the player has open. */
public record ClaimTrayPayload() implements CustomPacketPayload {
    public static final ClaimTrayPayload INSTANCE = new ClaimTrayPayload();
    public static final Type<ClaimTrayPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "claim_tray"));
    public static final StreamCodec<FriendlyByteBuf, ClaimTrayPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
