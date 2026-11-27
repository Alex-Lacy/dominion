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
    private final Map<UUID, Integer> colours = new java.util.LinkedHashMap<>();
    private final Map<UUID, String> names = new java.util.HashMap<>();
    private final Set<UUID> hideOutline = new HashSet<>();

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
        colours.forEach((u, c) -> sb.append("colour ").append(u).append(' ').append(c).append('\n'));
        for (UUID u : hideOutline) sb.append("nooutline ").append(u).append('\n');
        names.forEach((u, n) -> sb.append("name ").append(u).append(' ').append(n).append('\n'));
        return sb.toString();
    }

    public static ClaimState parse(String text) {
        ClaimState s = new ClaimState();
        for (String line : text.split("\n")) {
            String[] f = line.strip().split("\\s+");
            switch (f[0]) {
                case "layout" -> s.layout = ClaimLayout.parse(line.strip().substring("layout".length()));
                case "cell" -> s.map.forceClaim(UUID.fromString(f[3]), new CellPos(Integer.parseInt(f[1]), Integer.parseInt(f[2])));
                case "stone" -> s.givenStone.add(UUID.fromString(f[1]));
                case "colour" -> s.colours.put(UUID.fromString(f[1]), Integer.parseInt(f[2]));
                case "nooutline" -> s.hideOutline.add(UUID.fromString(f[1]));
                case "name" -> { if (f.length > 2) s.names.put(UUID.fromString(f[1]), f[2]); }
                default -> { }
            }
        }
        return s;
    }
}
