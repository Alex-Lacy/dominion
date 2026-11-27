package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server to client: every territory as rectangles of cells, for minimaps and the border outline, and how far
 * from the player to draw that outline (0 = hidden). Sent on login, when claims change and on /claim outline.
 */
public record TerritoryPayload(int cellBlocks, List<Area> areas, int outlineRange) implements CustomPacketPayload {
    /** Cells x0..x1, z0..z1 (inclusive) owned by one player. */
    public record Area(String owner, int rgb, int x0, int z0, int x1, int z1) {}

    public TerritoryPayload(int cellBlocks, List<Area> areas) {
        this(cellBlocks, areas, 0);
    }

    public TerritoryPayload withOutlineRange(int range) {
        return new TerritoryPayload(cellBlocks, areas, range);
    }

    public static final Type<TerritoryPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "territories"));
    public static final StreamCodec<FriendlyByteBuf, TerritoryPayload> CODEC = StreamCodec.of(TerritoryPayload::write, TerritoryPayload::read);

    static void write(FriendlyByteBuf buf, TerritoryPayload p) {
        buf.writeVarInt(p.cellBlocks);
        buf.writeVarInt(p.areas.size());
        for (Area a : p.areas) {
            buf.writeUtf(a.owner);
            buf.writeInt(a.rgb);
            buf.writeVarInt(a.x0).writeVarInt(a.z0).writeVarInt(a.x1).writeVarInt(a.z1);
        }
        buf.writeVarInt(p.outlineRange);
    }

    static TerritoryPayload read(FriendlyByteBuf buf) {
        int cb = buf.readVarInt(), n = buf.readVarInt();
        if (n < 0 || n > 100_000) throw new IllegalArgumentException("bad territory count " + n);
        List<Area> areas = new ArrayList<>(n);
        for (int i = 0; i < n; i++) areas.add(new Area(buf.readUtf(), buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
        return new TerritoryPayload(cb, List.copyOf(areas), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
