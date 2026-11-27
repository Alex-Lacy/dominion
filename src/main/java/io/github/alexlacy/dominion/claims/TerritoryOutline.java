package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.PlayerColours;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Shows each player the territory borders near them as a faint, low curtain of dust in the owner's colour
 * (seen only by that player, so it costs nothing for others), and says "Entering AL's land" when they cross one.
 */
public final class TerritoryOutline {
    /** Ticks between updates: dust lasts about a second, so this keeps the line steady without crowding it. */
    static final int PERIOD = 10;
    private static final Map<UUID, Optional<UUID>> LAST_OWNER = new HashMap<>();
    private static final Map<Integer, DustParticleOptions> DUST = new HashMap<>();

    private TerritoryOutline() {}

    public static void tick(MinecraftServer server) {
        var s = Claims.session();
        if (s == null || server.getTickCount() % PERIOD != 0) return;
        ServerLevel level = server.overworld();
        ClaimMap map = s.state().map();
        int range = DominionConfig.OUTLINE_RANGE.getAsInt();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != level) {
                LAST_OWNER.remove(p.getUUID());
                continue;
            }
            borderMessage(p, map);
            if (range > 0 && !s.state().hidesOutline(p.getUUID())) draw(level, p, map, s.layout().cellBlocks(), range);
        }
    }

    public static void clear() {
        LAST_OWNER.clear();
    }

    private static void borderMessage(ServerPlayer p, ClaimMap map) {
        Optional<UUID> now = map.owner(Claims.cellAt(p.blockPosition()));
        Optional<UUID> before = LAST_OWNER.put(p.getUUID(), now);
        if (before == null || before.equals(now) || !DominionConfig.BORDER_MESSAGES.getAsBoolean()) return;
        Component msg;
        if (now.isPresent()) {
            UUID o = now.get();
            String text = o.equals(p.getUUID()) ? "Entering your land" : "Entering " + Claims.nameOf(o) + "'s land";
            msg = Component.literal(text).withColor(colour(o));
        } else {
            UUID o = before.get();
            String text = o.equals(p.getUUID()) ? "Leaving your land: wilderness" : "Leaving " + Claims.nameOf(o) + "'s land: wilderness";
            msg = Component.literal(text).withColor(0xC0C0C0);
        }
        p.sendOverlayMessage(msg);
    }

    static int colour(UUID owner) {
        var s = Claims.session();
        return s == null ? 0xFFFFFF : PlayerColours.rgb(s.state().colour(owner));
    }

    /** One dust mote every 2 blocks along each border line within range, at a random height up to 2 blocks. */
    private static int draw(ServerLevel level, ServerPlayer p, ClaimMap map, int cb, int range) {
        int motes = 0;
        RandomSource rnd = p.getRandom();
        int px = p.getBlockX(), pz = p.getBlockZ();
        int min = -range, max = range;
        long r2 = (long) range * range;
        // Lines of constant x (between cell columns k-1 and k), then lines of constant z.
        for (int axis = 0; axis < 2; axis++) {
            int pa = axis == 0 ? px : pz, pb = axis == 0 ? pz : px;
            for (int k = Math.floorDiv(pa + min, cb) + 1; k * cb <= pa + max; k++) {
                int line = k * cb;
                for (int b = Math.floorDiv(pb + min, 2) * 2; b <= pb + max; b += 2) {
                    long da = line - pa, db = b - pb;
                    if (da * da + db * db > r2) continue;
                    int cellB = Math.floorDiv(b, cb);
                    CellPos lo = axis == 0 ? new CellPos(k - 1, cellB) : new CellPos(cellB, k - 1);
                    CellPos hi = axis == 0 ? new CellPos(k, cellB) : new CellPos(cellB, k);
                    UUID a = map.owner(lo).orElse(null), c = map.owner(hi).orElse(null);
                    if (Objects.equals(a, c)) continue;
                    // Each owned side gets its own line a hair inside its land, so two neighbours show two colours.
                    if (a != null) motes += mote(level, p, rnd, axis, line - 0.2, b + 0.5, line - 1, b, a);
                    if (c != null) motes += mote(level, p, rnd, axis, line + 0.2, b + 0.5, line, b, c);
                }
            }
        }
        return motes;
    }

    /** For the CI check: how many motes one update shows this player. */
    public static int motesFor(ServerPlayer p) {
        var s = Claims.session();
        if (s == null) return 0;
        return draw((ServerLevel) p.level(), p, s.state().map(), s.layout().cellBlocks(), DominionConfig.OUTLINE_RANGE.getAsInt());
    }

    private static int mote(ServerLevel level, ServerPlayer p, RandomSource rnd, int axis, double along, double across,
                             int blockA, int blockB, UUID owner) {
        int x = axis == 0 ? blockA : blockB, z = axis == 0 ? blockB : blockA;
        if (!level.isLoaded(new BlockPos(x, 0, z))) return 0;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        double dx = axis == 0 ? along : across, dz = axis == 0 ? across : along;
        DustParticleOptions dust = DUST.computeIfAbsent(colour(owner), rgb -> new DustParticleOptions(rgb, 0.7f));
        level.sendParticles(p, dust, false, false, dx, y + 0.15 + rnd.nextDouble() * 1.8, dz, 1, 0, 0, 0, 0);
        return 1;
    }
}
