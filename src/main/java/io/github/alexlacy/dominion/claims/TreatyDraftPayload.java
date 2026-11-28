package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A treaty table's draft. Server to client: the current draft, for whoever has the table open. Client to server
 * (from the owner): the tier and terms they've set; the guest's name is ignored that way.
 */
public record TreatyDraftPayload(int tier, String terms, String guestName) implements CustomPacketPayload {
    public static final Type<TreatyDraftPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "treaty_draft"));
    public static final StreamCodec<FriendlyByteBuf, TreatyDraftPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.tier);
                buf.writeUtf(p.terms, 512);
                buf.writeUtf(p.guestName, 64);
            },
            buf -> new TreatyDraftPayload(buf.readVarInt(), buf.readUtf(512), buf.readUtf(64)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
