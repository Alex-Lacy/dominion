package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.Strongholds;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jspecify.annotations.Nullable;

/**
 * Dominion's strongholds in the running game: their positions (for the structure placement patch) and
 * the dig rule. In the wilderness only placed blocks can normally be broken, which would seal a
 * stronghold underground; inside a planned stronghold's footprint, from its lowest room up to the sky,
 * anyone may dig.
 */
public final class StrongholdSites {
    private StrongholdSites() {}

    private static final Map<Strongholds.Site, BoundingBox> BOXES = new ConcurrentHashMap<>();
    private static final Map<Strongholds.Site, BoundingBox> ROOMS = new ConcurrentHashMap<>();
    private static final BoundingBox NONE = new BoundingBox(0, 0, 0, 0, 0, 0);

    /** Planned stronghold chunks for this biome source, or null to leave vanilla's rings alone. */
    public static @Nullable List<ChunkPos> ringPositions(BiomeSource source, long seed, Holder<StructureSet> set) {
        if (!(source instanceof DominionBiomeSource dominion) || !set.is(BuiltinStructureSets.STRONGHOLDS)) return null;
        ContinentPlan plan = ActivePlan.activate(seed, dominion.config());
        return Strongholds.sites(plan, dominion.players()).stream().map(s -> new ChunkPos(s.chunkX(), s.chunkZ())).toList();
    }

    /** The planned sites of the running Dominion overworld (empty in other worlds). */
    public static List<Strongholds.Site> sites(ServerLevel level) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null || level.dimension() != Level.OVERWORLD
                || !(level.getChunkSource().getGenerator().getBiomeSource() instanceof DominionBiomeSource dominion)) return List.of();
        return Strongholds.sites(plan, dominion.players());
    }

    /**
     * May anyone break the natural block at pos because it's in the shaft down to a stronghold's End portal
     * room: the column over the room (and 8 blocks around it), from the room's floor up. The rest of the
     * stronghold's footprint follows the normal wilderness rules.
     */
    public static boolean mayDig(ServerLevel level, BlockPos pos) {
        for (Strongholds.Site s : sites(level)) {
            if (Math.abs(pos.getX() - s.x()) > 160 || Math.abs(pos.getZ() - s.z()) > 160) continue;
            BoundingBox room = portalRoom(level, s);
            if (room != NONE && pos.getX() >= room.minX() && pos.getX() <= room.maxX()
                    && pos.getZ() >= room.minZ() && pos.getZ() <= room.maxZ() && pos.getY() >= room.minY()) {
                return true;
            }
        }
        return false;
    }

    /** The stronghold's footprint (loads its start chunk once, then cached). */
    public static BoundingBox box(ServerLevel level, Strongholds.Site s) {
        return BOXES.computeIfAbsent(s, k -> {
            var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.STRONGHOLD).value();
            var start = level.getChunk(k.chunkX(), k.chunkZ()).getStartForStructure(structure);
            return start != null && start.isValid() ? start.getBoundingBox() : NONE;
        });
    }

    /** The End portal room, with 8 blocks around it: no one may claim over this. NONE if not generated. */
    public static BoundingBox portalRoom(ServerLevel level, Strongholds.Site s) {
        return ROOMS.computeIfAbsent(s, k -> {
            var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.STRONGHOLD).value();
            var start = level.getChunk(k.chunkX(), k.chunkZ()).getStartForStructure(structure);
            if (start == null || !start.isValid()) return NONE;
            return start.getPieces().stream().filter(p -> p.getClass().getSimpleName().contains("PortalRoom")).findFirst()
                    .map(p -> p.getBoundingBox().inflatedBy(8)).orElse(NONE);
        });
    }

    public static boolean isNone(BoundingBox box) {
        return box == NONE;
    }

    public static void clear() {
        ROOMS.clear();
        BOXES.clear();
    }
}
