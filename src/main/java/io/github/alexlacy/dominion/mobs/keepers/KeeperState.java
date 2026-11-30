package io.github.alexlacy.dominion.mobs.keepers;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saved with the world (data/dominion_keepers.dat): Keepers of the Sea killed, and when the next may come (game time). */
public final class KeeperState extends SavedData {
    public static final Codec<KeeperState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("sea_kills", 0).forGetter(KeeperState::seaKills),
            Codec.LONG.optionalFieldOf("sea_cooldown_until", 0L).forGetter(KeeperState::seaCooldownUntil)
    ).apply(i, KeeperState::new));

    public static final SavedDataType<KeeperState> TYPE = new SavedDataType<>(Identifier.parse("dominion:keepers"), KeeperState::new, CODEC);

    private int seaKills;
    private long seaCooldownUntil;

    public KeeperState() {}

    private KeeperState(int seaKills, long seaCooldownUntil) {
        this.seaKills = Math.max(0, seaKills);
        this.seaCooldownUntil = seaCooldownUntil;
    }

    public int seaKills() {
        return seaKills;
    }

    public long seaCooldownUntil() {
        return seaCooldownUntil;
    }

    public void killedSea(long cooldownUntil) {
        seaKills++;
        seaCooldownUntil = cooldownUntil;
        setDirty();
    }

    public void set(int kills, long cooldownUntil) {
        seaKills = Math.max(0, kills);
        seaCooldownUntil = cooldownUntil;
        setDirty();
    }
}
