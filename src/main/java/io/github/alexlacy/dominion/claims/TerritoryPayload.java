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
 *
 * <p>The last three say what the land means to the player it is sent to, so the outline can show it: you is their
 * own name as an owner, allies the owners they hold a treaty from, and sieged the cells (packed, see cell()) with
 * a siege camp set against them.
 */
public record TerritoryPayload(int cellBlocks, List<Area> areas, int outlineRange, String you, List<String> allies, List<Long> sieged) implements CustomPacketPayload {
    /** Cells x0..x1, z0..z1 (inclusive) owned by one player. */
    public record Area(String owner, int rgb, int x0, int z0, int x1, int z1) {}

    public TerritoryPayload(int cellBlocks, List<Area> areas) {
        this(cellBlocks, areas, 0, "", List.of(), List.of());
    }

    public TerritoryPayload withSieged(List<Long> cells) {
        return new TerritoryPayload(cellBlocks, areas, outlineRange, you, allies, List.copyOf(cells));
    }

    /** The copy for one player: their outline range, their own name and whose land they hold a treaty for. */
    public TerritoryPayload forViewer(int range, String name, List<String> treatyFrom) {
        return new TerritoryPayload(cellBlocks, areas, range, name, List.copyOf(treatyFrom), sieged);
    }

    /** A cell packed into one number, as sieged lists them. */
    public static long cell(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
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
        buf.writeUtf(p.you);
        buf.writeVarInt(p.allies.size());
        for (String a : p.allies) buf.writeUtf(a);
        buf.writeVarInt(p.sieged.size());
        for (long c : p.sieged) buf.writeLong(c);
    }

    static TerritoryPayload read(FriendlyByteBuf buf) {
        int cb = buf.readVarInt(), n = buf.readVarInt();
        if (n < 0 || n > 100_000) throw new IllegalArgumentException("bad territory count " + n);
        List<Area> areas = new ArrayList<>(n);
        for (int i = 0; i < n; i++) areas.add(new Area(buf.readUtf(), buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
        int range = buf.readVarInt();
        String you = buf.readUtf();
        int na = buf.readVarInt();
        if (na < 0 || na > 10_000) throw new IllegalArgumentException("bad ally count " + na);
        List<String> allies = new ArrayList<>(na);
        for (int i = 0; i < na; i++) allies.add(buf.readUtf());
        int ns = buf.readVarInt();
        if (ns < 0 || ns > 10_000) throw new IllegalArgumentException("bad siege count " + ns);
        List<Long> sieged = new ArrayList<>(ns);
        for (int i = 0; i < ns; i++) sieged.add(buf.readLong());
        return new TerritoryPayload(cb, List.copyOf(areas), range, you, List.copyOf(allies), List.copyOf(sieged));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
