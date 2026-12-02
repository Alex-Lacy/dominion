package io.github.alexlacy.dominion.claims;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimLayout;
import io.github.alexlacy.dominion.core.ClaimMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * Claims saved with the world (data/dominion_claims.dat): the layout picked when the world was first opened,
 * who owns which cell, and who has had their Founding Stone. Stored as plain text inside the NBT so the format
 * is easy to read and stays the same if Minecraft's codecs change.
 */
public final class ClaimState extends SavedData {
    public static final Codec<ClaimState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("claims").forGetter(ClaimState::format)
    ).apply(i, ClaimState::parse));

    public static final SavedDataType<ClaimState> TYPE = new SavedDataType<>(Identifier.parse("dominion:claims"), ClaimState::new, CODEC);

    private @Nullable ClaimLayout layout;
    private final ClaimMap map = new ClaimMap();
    private final Set<UUID> givenStone = new HashSet<>();
    /** Players who have picked their start cell on the start map. */
    private final Set<UUID> started = new HashSet<>();
    /** Players whose territory an admin has moved (/dominion refound): no second settler kit. */
    private final Set<UUID> refounded = new HashSet<>();
    private final Map<UUID, Integer> colours = new java.util.LinkedHashMap<>();
    private final Map<UUID, String> names = new java.util.HashMap<>();
    /** When each player was last online (ms), and when offline decay last took a cell from them. */
    private final Map<UUID, Long> lastSeen = new java.util.HashMap<>(), lastOfflineDecay = new java.util.HashMap<>();

    public void seen(UUID player, long now) {
        lastSeen.put(player, now);
        lastOfflineDecay.remove(player);
        setDirty();
    }

    public long lastSeen(UUID player) {
        return lastSeen.getOrDefault(player, 0L);
    }

    public long lastOfflineDecay(UUID player) {
        return lastOfflineDecay.getOrDefault(player, 0L);
    }

    public void offlineDecayed(UUID player, long now) {
        lastOfflineDecay.put(player, now);
        setDirty();
    }
    private final Set<UUID> hideOutline = new HashSet<>();
    /** The live deed for each bought cell: a deed item counts only if it carries this serial. */
    private final Map<CellPos, Long> deeds = new java.util.HashMap<>();
    private long nextSerial = 1;
    /** Founding (home, a 3x3) and outpost (one cell) cells, mapped to their centre: never deeded, bought or sold. */
    private final Map<CellPos, CellPos> core = new java.util.HashMap<>();
    /** One anchor per founding or outpost: its altar's position (null while unplaced) and its decay clock. */
    private final Map<CellPos, Anchor> anchors = new java.util.HashMap<>();

    /** A founding ("home") 3x3 or an outpost's single cell, centred on centre, and where its altar stands. Times are real ms. */
    public static final class Anchor {
        public final CellPos centre;
        public final UUID owner;
        public final boolean home;
        public net.minecraft.core.@Nullable BlockPos altar;
        public long lostSince, lastDecay;

        Anchor(CellPos centre, UUID owner, boolean home) {
            this.centre = centre;
            this.owner = owner;
            this.home = home;
        }
    }

    public ClaimState() {}

    public @Nullable ClaimLayout layout() {
        return layout;
    }

    public void setLayout(ClaimLayout layout) {
        this.layout = layout;
        setDirty();
    }

    public ClaimMap map() {
        return map;
    }

    public boolean hasHadStone(UUID player) {
        return givenStone.contains(player);
    }

    public boolean hasStarted(UUID player) {
        return started.contains(player);
    }

    public void markStarted(UUID player) {
        if (started.add(player)) setDirty();
    }

    public boolean hasRefounded(UUID player) {
        return refounded.contains(player);
    }

    public void markRefounded(UUID player) {
        if (refounded.add(player)) setDirty();
    }

    public void markStoneGiven(UUID player) {
        if (givenStone.add(player)) setDirty();
    }

    /** The player's territory colour (see PlayerColours), handed out the first time it's asked for. */
    public int colour(UUID player) {
        Integer c = colours.get(player);
        if (c == null) {
            c = io.github.alexlacy.dominion.core.PlayerColours.nextFree(colours.values());
            colours.put(player, c);
            setDirty();
        }
        return c;
    }

    /** Is this colour taken by someone other than player? */
    public boolean colourTaken(int colour, UUID player) {
        for (var e : colours.entrySet()) if (e.getValue() == colour && !e.getKey().equals(player)) return true;
        return false;
    }

    public void setColour(UUID player, int colour) {
        colours.put(player, colour);
        setDirty();
    }

    public boolean hidesOutline(UUID player) {
        return hideOutline.contains(player);
    }

    /** Flips whether the player sees territory outlines. Returns true if they now see them. */
    public boolean toggleOutline(UUID player) {
        setDirty();
        if (hideOutline.remove(player)) return true;
        hideOutline.add(player);
        return false;
    }

    /** The name the player last joined with, or null if they never have. */
    public @Nullable String name(UUID player) {
        return names.get(player);
    }

    public void setName(UUID player, String name) {
        if (!name.equals(names.put(player, name))) setDirty();
    }

    // ----- deeds -----

    /** A new deed serial for the cell; any older deed for it stops counting. */
    public long mintDeed(CellPos cell) {
        long serial = nextSerial++;
        deeds.put(cell, serial);
        setDirty();
        return serial;
    }

    public long deedSerial(CellPos cell) {
        return deeds.getOrDefault(cell, 0L);
    }

    public void voidDeed(CellPos cell) {
        if (deeds.remove(cell) != null) setDirty();
    }

    public Map<CellPos, Long> deeds() {
        return java.util.Collections.unmodifiableMap(deeds);
    }

    // ----- founding cells and their altars -----

    /** Records a new founding 3x3 or outpost cell and its altar (null if it couldn't be set down). */
    public Anchor anchor(CellPos centre, UUID owner, boolean home, net.minecraft.core.@Nullable BlockPos altar, long now) {
        Anchor a = new Anchor(centre, owner, home);
        a.altar = altar == null ? null : altar.immutable();
        a.lostSince = altar == null ? now : 0;
        anchors.put(centre, a);
        int r = home ? 1 : 0;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) core.put(new CellPos(centre.x() + dx, centre.z() + dz), centre);
        setDirty();
        return a;
    }

    /** The anchor (home 3x3 or outpost cell) that holds this cell, or null for an ordinary (bought) cell. */
    public @Nullable Anchor anchorOf(CellPos cell) {
        CellPos c = core.get(cell);
        return c == null ? null : anchors.get(c);
    }

    public java.util.Collection<Anchor> anchors() {
        return java.util.List.copyOf(anchors.values());
    }

    public void placeAltar(Anchor a, net.minecraft.core.BlockPos pos) {
        a.altar = pos.immutable();
        a.lostSince = 0;
        a.lastDecay = 0;
        setDirty();
    }

    public void altarRemoved(Anchor a, long now) {
        a.altar = null;
        if (a.lostSince == 0) a.lostSince = now;
        setDirty();
    }

    /** A cell of a 3x3 went back to the wild: it isn't a founding cell any more; the anchor goes with its last cell. */
    public void forgetCore(CellPos cell) {
        CellPos c = core.remove(cell);
        if (c != null && !core.containsValue(c)) anchors.remove(c);
        setDirty();
    }

    /**
     * Text form, one entry per line:
     * <pre>
     * layout &lt;cellChunks&gt; &lt;claimableCells&gt; &lt;players&gt; &lt;foundingGapCells&gt;
     * cell &lt;x&gt; &lt;z&gt; &lt;owner uuid&gt;
     * stone &lt;player uuid&gt;
     * colour &lt;player uuid&gt; &lt;index&gt;
     * name &lt;player uuid&gt; &lt;name&gt;
     * </pre>
     */
    public String format() {
        StringBuilder sb = new StringBuilder();
        if (layout != null) sb.append("layout ").append(layout.format()).append('\n');
        for (Map.Entry<CellPos, UUID> e : map.all().entrySet()) {
            sb.append("cell ").append(e.getKey().x()).append(' ').append(e.getKey().z()).append(' ').append(e.getValue()).append('\n');
        }
        for (UUID u : givenStone) sb.append("stone ").append(u).append('\n');
        for (UUID u : refounded) sb.append("refounded ").append(u).append('\n');
        for (UUID u : started) sb.append("started ").append(u).append('\n');
        colours.forEach((u, c) -> sb.append("colour ").append(u).append(' ').append(c).append('\n'));
        for (UUID u : hideOutline) sb.append("nooutline ").append(u).append('\n');
        names.forEach((u, n) -> sb.append("name ").append(u).append(' ').append(n).append('\n'));
        sb.append("serial ").append(nextSerial).append('\n');
        lastSeen.forEach((u, t) -> sb.append("seen ").append(u).append(' ').append(t).append('\n'));
        lastOfflineDecay.forEach((u, t) -> sb.append("offdecay ").append(u).append(' ').append(t).append('\n'));
        map.boughtCounts().forEach((u, n) -> sb.append("bought ").append(u).append(' ').append(n).append('\n'));
        deeds.forEach((c, n) -> sb.append("deed ").append(c.x()).append(' ').append(c.z()).append(' ').append(n).append('\n'));
        anchors.values().forEach(a -> sb.append("anchor ").append(a.centre.x()).append(' ').append(a.centre.z()).append(' ').append(a.owner)
                .append(' ').append(a.home ? "home" : "outpost").append(' ').append(a.altar == null ? "-" : a.altar.getX() + "," + a.altar.getY() + "," + a.altar.getZ())
                .append(' ').append(a.lostSince).append(' ').append(a.lastDecay).append('\n'));
        core.forEach((c, centre) -> sb.append("core ").append(c.x()).append(' ').append(c.z()).append(' ').append(centre.x()).append(' ').append(centre.z()).append('\n'));
        return sb.toString();
    }

    public static ClaimState parse(String text) {
        ClaimState s = new ClaimState();
        for (String line : text.split("\n")) {
            String[] f = line.strip().split("\\s+");
            // A damaged line is skipped and logged: one bad line must not lose every claim in the world.
            try {
                parseLine(s, line, f);
            } catch (RuntimeException e) {
                io.github.alexlacy.dominion.Dominion.LOGGER.warn("Dominion claims: skipped a damaged line in the saved claims: '{}'", line.strip());
            }
        }
        return s;
    }

    private static void parseLine(ClaimState s, String line, String[] f) {
        switch (f[0]) {
            case "layout" -> s.layout = ClaimLayout.parse(line.strip().substring("layout".length()));
            case "cell" -> s.map.forceClaim(UUID.fromString(f[3]), new CellPos(Integer.parseInt(f[1]), Integer.parseInt(f[2])));
            case "stone" -> s.givenStone.add(UUID.fromString(f[1]));
            case "refounded" -> s.refounded.add(UUID.fromString(f[1]));
            case "started" -> s.started.add(UUID.fromString(f[1]));
            case "colour" -> s.colours.put(UUID.fromString(f[1]), Integer.parseInt(f[2]));
            case "nooutline" -> s.hideOutline.add(UUID.fromString(f[1]));
            case "name" -> { if (f.length > 2) s.names.put(UUID.fromString(f[1]), f[2]); }
            case "serial" -> s.nextSerial = Long.parseLong(f[1]);
            case "bought" -> s.map.setBought(UUID.fromString(f[1]), Integer.parseInt(f[2]));
            case "seen" -> s.lastSeen.put(UUID.fromString(f[1]), Long.parseLong(f[2]));
            case "offdecay" -> s.lastOfflineDecay.put(UUID.fromString(f[1]), Long.parseLong(f[2]));
            case "deed" -> s.deeds.put(new CellPos(Integer.parseInt(f[1]), Integer.parseInt(f[2])), Long.parseLong(f[3]));
            case "core" -> s.core.put(new CellPos(Integer.parseInt(f[1]), Integer.parseInt(f[2])), new CellPos(Integer.parseInt(f[3]), Integer.parseInt(f[4])));
            case "anchor" -> {
                CellPos c = new CellPos(Integer.parseInt(f[1]), Integer.parseInt(f[2]));
                Anchor a = new Anchor(c, UUID.fromString(f[3]), f[4].equals("home"));
                if (!f[5].equals("-")) {
                    String[] xyz = f[5].split(",");
                    a.altar = new net.minecraft.core.BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
                }
                a.lostSince = Long.parseLong(f[6]);
                a.lastDecay = Long.parseLong(f[7]);
                s.anchors.put(c, a);
            }
            default -> { }
        }
    }
}
