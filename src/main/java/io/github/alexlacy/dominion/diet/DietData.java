package io.github.alexlacy.dominion.diet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.core.Diet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Every player's diet, saved with the world (data/dominion_diet.dat) as "uuid meals level...". Kept through death. */
public final class DietData extends SavedData {
    public static final Codec<DietData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("diet").forGetter(DietData::format)
    ).apply(i, DietData::parse));

    public static final SavedDataType<DietData> TYPE = new SavedDataType<>(Identifier.parse("dominion:diet"), DietData::new, CODEC);

    private final Map<UUID, Diet.State> players = new HashMap<>();

    public DietData() {}

    public Diet.State get(UUID p) {
        return players.getOrDefault(p, Diet.State.fresh());
    }

    public void set(UUID p, Diet.State s) {
        players.put(p, s);
        setDirty();
    }

    public String format() {
        StringBuilder sb = new StringBuilder();
        players.forEach((u, s) -> sb.append(u).append(' ').append(s.format()).append('\n'));
        return sb.toString();
    }

    public static DietData parse(String text) {
        DietData d = new DietData();
        for (String line : text.split("\n")) {
            int sp = line.indexOf(' ');
            if (sp < 0) continue;
            try {
                d.players.put(UUID.fromString(line.substring(0, sp)), Diet.State.parse(line.substring(sp + 1)));
            } catch (RuntimeException ignored) {
                // a damaged line is skipped
            }
        }
        return d;
    }
}
