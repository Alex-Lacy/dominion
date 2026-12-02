package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server to client: the cells around a claim table, row by row from the north-west corner.
 * canPay is true when the player stands at a table and may pay for any open cell shown. picker: a new player's
 * start map (pick a cell to drop into; cells with ore veins marked, not named).
 */
public record ClaimMapPayload(int centreX, int centreZ, int radius, int hereX, int hereZ, int selX, int selZ,
                              boolean canPay, String note, List<Cell> cells, boolean picker) implements CustomPacketPayload {
    /** Cell kinds, in the order the screen's legend lists them. */
    public static final byte MINE = 0, OPEN = 1, WILD = 2, OTHER = 3, STRONGHOLD = 4, SEA = 5;

    /**
     * biomeRgb colours the cell by its main biome. owner is the owner's name ("" if none) and rgb their territory colour,
     * so the map can tell players apart. price (OPEN cells, else "") is what the cell costs this player, and need what of
     * that they still lack ("" when they can pay): kept apart from detail so the screen can pin them by the Pay button.
     */
    public record Cell(byte kind, String biome, String detail, String owner, int rgb, boolean vein, int biomeRgb, String price, String need) {}

    public static final Type<ClaimMapPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "claim_map"));
    public static final StreamCodec<FriendlyByteBuf, ClaimMapPayload> CODEC = StreamCodec.of(ClaimMapPayload::write, ClaimMapPayload::read);

    public int side() {
        return 2 * radius + 1;
    }

    public Cell cell(int cellX, int cellZ) {
        int dx = cellX - centreX + radius, dz = cellZ - centreZ + radius;
        if (dx < 0 || dz < 0 || dx >= side() || dz >= side()) return null;
        return cells.get(dz * side() + dx);
    }

    static void write(FriendlyByteBuf buf, ClaimMapPayload p) {
        buf.writeVarInt(p.centreX).writeVarInt(p.centreZ).writeVarInt(p.radius).writeVarInt(p.hereX).writeVarInt(p.hereZ)
                .writeVarInt(p.selX).writeVarInt(p.selZ);
        buf.writeBoolean(p.canPay);
        buf.writeUtf(p.note);
        buf.writeVarInt(p.cells.size());
        for (Cell c : p.cells) {
            buf.writeByte(c.kind);
            buf.writeUtf(c.biome);
            buf.writeUtf(c.detail);
            buf.writeUtf(c.owner);
            buf.writeInt(c.rgb);
            buf.writeBoolean(c.vein);
            buf.writeInt(c.biomeRgb);
            buf.writeUtf(c.price);
            buf.writeUtf(c.need);
        }
        buf.writeBoolean(p.picker);
    }

    static ClaimMapPayload read(FriendlyByteBuf buf) {
        int cx = buf.readVarInt(), cz = buf.readVarInt(), r = buf.readVarInt(), hx = buf.readVarInt(), hz = buf.readVarInt();
        int sx = buf.readVarInt(), sz = buf.readVarInt();
        boolean canPay = buf.readBoolean();
        String note = buf.readUtf();
        int n = buf.readVarInt();
        if (n < 0 || n > 4096) throw new IllegalArgumentException("bad claim map size " + n);
        List<Cell> cells = new ArrayList<>(n);
        for (int i = 0; i < n; i++) cells.add(new Cell(buf.readByte(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readInt(), buf.readBoolean(), buf.readInt(), buf.readUtf(), buf.readUtf()));
        return new ClaimMapPayload(cx, cz, r, hx, hz, sx, sz, canPay, note, List.copyOf(cells), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
