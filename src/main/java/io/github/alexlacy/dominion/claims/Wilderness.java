package io.github.alexlacy.dominion.claims;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Blocks players placed in unclaimed land. They can be broken by anyone and vanish 10 to 30 minutes after
 * placing, so the wilderness stays unspoiled until someone claims it (design: rules by zone). Natural blocks in
 * the wilderness can't be broken at all. Saved with the world so a restart doesn't make camps permanent.
 */
public final class Wilderness extends SavedData {
    public static final Codec<Wilderness> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("placed").forGetter(Wilderness::format)
    ).apply(i, Wilderness::parse));
    public static final SavedDataType<Wilderness> TYPE = new SavedDataType<>(Identifier.parse("dominion:wilderness"), Wilderness::new, CODEC);

    /** Shortest and longest life of a placed block, in ticks (10 and 30 minutes). */
    public static final long MIN_LIFE = 10 * 60 * 20, MAX_LIFE = 30 * 60 * 20;

    private final Map<Long, Long> expiry = new HashMap<>();
    private final Random random = new Random();

    public Wilderness() {}

    public static Wilderness of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public boolean isPlaced(BlockPos pos) {
        return expiry.containsKey(pos.asLong());
    }

    public void placed(BlockPos pos, long now) {
        long min = io.github.alexlacy.dominion.DominionConfig.WILDERNESS_DECAY_MIN.getAsInt() * 60L * 20L;
        long max = Math.max(min, io.github.alexlacy.dominion.DominionConfig.WILDERNESS_DECAY_MAX.getAsInt() * 60L * 20L);
        expiry.put(pos.asLong(), now + min + (long) (random.nextDouble() * (max - min)));
        setDirty();
    }

    public void forget(BlockPos pos) {
        if (expiry.remove(pos.asLong()) != null) setDirty();
    }

    public int size() {
        return expiry.size();
    }

    /** Removes placed blocks whose time is up, where their chunk is loaded. Returns how many went. */
    public int decay(ServerLevel level, long now) {
        int n = 0;
        for (Iterator<Map.Entry<Long, Long>> it = expiry.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Long> e = it.next();
            if (e.getValue() > now) continue;
            BlockPos pos = BlockPos.of(e.getKey());
            if (!level.isLoaded(pos)) continue;
            // removeBlock leaves a fluid's own water behind: a poured source is set to air so it dries up.
            if (level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
                level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            } else {
                level.removeBlock(pos, false);
            }
            it.remove();
            n++;
        }
        if (n > 0) setDirty();
        return n;
    }

    public String format() {
        StringBuilder sb = new StringBuilder();
        expiry.forEach((p, t) -> sb.append(p).append(' ').append(t).append('\n'));
        return sb.toString();
    }

    public static Wilderness parse(String text) {
        Wilderness w = new Wilderness();
        for (String line : text.split("\n")) {
            String[] f = line.strip().split(" ");
            if (f.length != 2) continue;
            try {
                w.expiry.put(Long.parseLong(f[0]), Long.parseLong(f[1]));
            } catch (NumberFormatException damaged) {
                // a damaged line is skipped
            }
        }
        return w;
    }
}
