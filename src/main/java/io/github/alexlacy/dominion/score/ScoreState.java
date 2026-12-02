package io.github.alexlacy.dominion.score;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * Victory point progress saved with the world (data/dominion_score.dat), as plain text like the claims:
 * Dominion achievements earned, token mobs killed, regions visited, who holds the Largest Territory and who
 * reached the target first.
 */
public final class ScoreState extends SavedData {
    public static final Codec<ScoreState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("score").forGetter(ScoreState::format)
    ).apply(i, ScoreState::parse));

    public static final SavedDataType<ScoreState> TYPE = new SavedDataType<>(Identifier.parse("dominion:score"), ScoreState::new, CODEC);

    private final Map<UUID, Set<String>> earned = new HashMap<>();
    private final Map<UUID, Set<String>> kills = new HashMap<>();
    private final Map<UUID, Set<Integer>> regions = new HashMap<>();
    private final Map<UUID, io.github.alexlacy.dominion.core.Offerings.Tally> offerings = new HashMap<>();
    private @Nullable UUID largest;
    private @Nullable UUID winner;

    public ScoreState() {}

    /** Altar offerings made, and when the last one was. */
    public io.github.alexlacy.dominion.core.Offerings.Tally offerings(UUID p) {
        return offerings.getOrDefault(p, io.github.alexlacy.dominion.core.Offerings.Tally.NONE);
    }

    public void offered(UUID p, long period) {
        offerings.put(p, offerings(p).offered(period));
        setDirty();
    }

    public Set<String> earned(UUID p) {
        return earned.getOrDefault(p, Set.of());
    }

    /** True if newly earned. */
    public boolean earn(UUID p, String achievement) {
        boolean added = earned.computeIfAbsent(p, k -> new TreeSet<>()).add(achievement);
        if (added) setDirty();
        return added;
    }

    public Set<String> kills(UUID p) {
        return kills.getOrDefault(p, Set.of());
    }

    public boolean kill(UUID p, String token) {
        boolean added = kills.computeIfAbsent(p, k -> new TreeSet<>()).add(token);
        if (added) setDirty();
        return added;
    }

    public Set<Integer> regions(UUID p) {
        return regions.getOrDefault(p, Set.of());
    }

    public boolean visit(UUID p, int region) {
        boolean added = regions.computeIfAbsent(p, k -> new TreeSet<>()).add(region);
        if (added) setDirty();
        return added;
    }

    public @Nullable UUID largest() {
        return largest;
    }

    public void setLargest(@Nullable UUID p) {
        if (!java.util.Objects.equals(largest, p)) {
            largest = p;
            setDirty();
        }
    }

    public @Nullable UUID winner() {
        return winner;
    }

    public void setWinner(UUID p) {
        winner = p;
        setDirty();
    }

    /** One line each: earn|kill|region &lt;uuid&gt; &lt;value&gt;, offer &lt;uuid&gt; &lt;made&gt; &lt;last period&gt;, largest &lt;uuid&gt;, winner &lt;uuid&gt;. */
    public String format() {
        StringBuilder sb = new StringBuilder();
        earned.forEach((u, s) -> s.forEach(a -> sb.append("earn ").append(u).append(' ').append(a).append('\n')));
        kills.forEach((u, s) -> s.forEach(k -> sb.append("kill ").append(u).append(' ').append(k).append('\n')));
        regions.forEach((u, s) -> s.forEach(r -> sb.append("region ").append(u).append(' ').append(r).append('\n')));
        offerings.forEach((u, t) -> sb.append("offer ").append(u).append(' ').append(t.made()).append(' ').append(t.lastPeriod()).append('\n'));
        if (largest != null) sb.append("largest ").append(largest).append('\n');
        if (winner != null) sb.append("winner ").append(winner).append('\n');
        return sb.toString();
    }

    public static ScoreState parse(String text) {
        ScoreState s = new ScoreState();
        for (String line : text.split("\n")) {
            String[] f = line.strip().split(" ");
            try {
                switch (f[0]) {
                    case "earn" -> s.earned.computeIfAbsent(UUID.fromString(f[1]), k -> new TreeSet<>()).add(f[2]);
                    case "kill" -> s.kills.computeIfAbsent(UUID.fromString(f[1]), k -> new TreeSet<>()).add(f[2]);
                    case "region" -> s.regions.computeIfAbsent(UUID.fromString(f[1]), k -> new TreeSet<>()).add(Integer.parseInt(f[2]));
                    case "offer" -> s.offerings.put(UUID.fromString(f[1]), new io.github.alexlacy.dominion.core.Offerings.Tally(Integer.parseInt(f[2]), Long.parseLong(f[3])));
                    case "largest" -> s.largest = UUID.fromString(f[1]);
                    case "winner" -> s.winner = UUID.fromString(f[1]);
                    default -> {}
                }
            } catch (RuntimeException ignored) {
                // a damaged line is skipped, not fatal
            }
        }
        return s;
    }
}
