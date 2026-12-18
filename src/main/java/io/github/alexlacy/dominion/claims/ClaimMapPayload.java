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
 * start map (pick a cell to drop into; cells with ore veins marked, not named, and the guaranteed ancient city).
 */
public record ClaimMapPayload(int centreX, int centreZ, int radius, int hereX, int hereZ, int selX, int selZ,
                              boolean canPay, String note, List<Cell> cells, boolean picker) implements CustomPacketPayload {
    /** Cell kinds, in the order the screen's legend lists them. */
    public static final byte MINE = 0, OPEN = 1, WILD = 2, OTHER = 3, SEA = 4;

    /**
     * biomeRgb colours the cell by its main biome. owner is the owner's name ("" if none) and rgb their territory colour,
     * so the map can tell players apart. price (OPEN cells, else "") is what the cell costs this player, and need what of
     * that they still lack ("" when they can pay): kept apart from detail so the screen can pin them by the Pay button.
     */
    public record Cell(byte kind, String biome, String detail, String owner, int rgb, boolean vein, int biomeRgb, String price, String need, boolean city) {
        /** A cell with no ancient city mark (every map but the start map). */
        public Cell(byte kind, String biome, String detail, String owner, int rgb, boolean vein, int biomeRgb, String price, String need) {
            this(kind, biome, detail, owner, rgb, vein, biomeRgb, price, need, false);
        }
    }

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

    /**
     * Neighbouring cells repeat the same biome names and descriptions, so each distinct string is sent once and
     * cells refer to it by number: a zoomed-out map is a fraction of the size it would be.
     */
    static void write(FriendlyByteBuf buf, ClaimMapPayload p) {
        buf.writeVarInt(p.centreX).writeVarInt(p.centreZ).writeVarInt(p.radius).writeVarInt(p.hereX).writeVarInt(p.hereZ)
                .writeVarInt(p.selX).writeVarInt(p.selZ);
        buf.writeBoolean(p.canPay);
        buf.writeUtf(p.note);
        java.util.Map<String, Integer> index = new java.util.LinkedHashMap<>();
        for (Cell c : p.cells) {
            for (String t : new String[] {c.biome, c.detail, c.owner, c.price, c.need}) index.putIfAbsent(t, index.size());
        }
        buf.writeVarInt(index.size());
        for (String t : index.keySet()) buf.writeUtf(t, MAX_TEXT);
        buf.writeVarInt(p.cells.size());
        for (Cell c : p.cells) {
            buf.writeByte(c.kind);
            buf.writeVarInt(index.get(c.biome));
            buf.writeVarInt(index.get(c.detail));
            buf.writeVarInt(index.get(c.owner));
            buf.writeInt(c.rgb);
            buf.writeBoolean(c.vein);
            buf.writeInt(c.biomeRgb);
            buf.writeVarInt(index.get(c.price));
            buf.writeVarInt(index.get(c.need));
            buf.writeBoolean(c.city);
        }
        buf.writeBoolean(p.picker);
    }

    private static final int MAX_TEXT = 32767;

    static ClaimMapPayload read(FriendlyByteBuf buf) {
        int cx = buf.readVarInt(), cz = buf.readVarInt(), r = buf.readVarInt(), hx = buf.readVarInt(), hz = buf.readVarInt();
        int sx = buf.readVarInt(), sz = buf.readVarInt();
        boolean canPay = buf.readBoolean();
        String note = buf.readUtf();
        int k = buf.readVarInt();
        if (k < 0 || k > 5 * 4096) throw new IllegalArgumentException("bad claim map text count " + k);
        String[] text = new String[k];
        for (int i = 0; i < k; i++) text[i] = buf.readUtf(MAX_TEXT);
        int n = buf.readVarInt();
        if (n < 0 || n > 4096) throw new IllegalArgumentException("bad claim map size " + n);
        List<Cell> cells = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            byte kind = buf.readByte();
            String biome = text[buf.readVarInt()], detail = text[buf.readVarInt()], owner = text[buf.readVarInt()];
            int rgb = buf.readInt();
            boolean vein = buf.readBoolean();
            int biomeRgb = buf.readInt();
            String price = text[buf.readVarInt()], need = text[buf.readVarInt()];
            cells.add(new Cell(kind, biome, detail, owner, rgb, vein, biomeRgb, price, need, buf.readBoolean()));
        }
        return new ClaimMapPayload(cx, cz, r, hx, hz, sx, sz, canPay, note, List.copyOf(cells), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
