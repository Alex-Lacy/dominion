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

    /**
     * Text form, one entry per line:
     * <pre>
     * layout &lt;cellChunks&gt; &lt;claimableCells&gt; &lt;players&gt; &lt;foundingGapCells&gt;
     * cell &lt;x&gt; &lt;z&gt; &lt;owner uuid&gt;
     * stone &lt;player uuid&gt;
     * </pre>
     */
    public String format() {
        StringBuilder sb = new StringBuilder();
        if (layout != null) sb.append("layout ").append(layout.format()).append('\n');
        for (Map.Entry<CellPos, UUID> e : map.all().entrySet()) {
            sb.append("cell ").append(e.getKey().x()).append(' ').append(e.getKey().z()).append(' ').append(e.getValue()).append('\n');
        }
        for (UUID u : givenStone) sb.append("stone ").append(u).append('\n');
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
                default -> { }
            }
        }
        return s;
    }
}
