package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client to server: the land's owner set the tier and terms on the treaty table they have open. */
public record TreatyEditPayload(int tier, String terms) implements CustomPacketPayload {
    public static final Type<TreatyEditPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "treaty_edit"));
    public static final StreamCodec<FriendlyByteBuf, TreatyEditPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.tier);
                buf.writeUtf(p.terms, 512);
            },
            buf -> new TreatyEditPayload(buf.readVarInt(), buf.readUtf(512)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
