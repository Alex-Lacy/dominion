package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.planner.ContinentPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/**
 * Can players reach the End? Reports the nearest Nether fortress (blaze rods) and where the
 * strongholds are relative to the continent.
 */
public final class EndAccessSmoke {
    private EndAccessSmoke() {}

    public static boolean run(ServerLevel overworld, ContinentPlan plan, StringBuilder out) {
        boolean ok = true;
        var server = overworld.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        var structures = overworld.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        if (nether == null) {
            out.append("end access: no Nether\n");
            return false;
        }
        var fortress = structures.getOrThrow(BuiltinStructures.FORTRESS);
        BlockPos centre = new BlockPos(0, 64, 0);
        var found = nether.getChunkSource().getGenerator().findNearestMapStructure(nether, HolderSet.direct(fortress), centre, 64, false);
        if (found == null) {
            out.append("end access: no Nether fortress within 1,000 blocks of the Nether's centre\n");
            ok = false;
        } else {
            BlockPos p = found.getFirst();
            out.append(String.format("end access: nearest Nether fortress at %d, %d (%.0f blocks from the centre)%n",
                    p.getX(), p.getZ(), Math.sqrt(p.distSqr(centre))));
        }
        // Strongholds: where the planner put them, on land, generated with a portal room, found by an eye of ender,
        // unclaimable, and dug down to from the surface even though it's wilderness.
        var sites = StrongholdSites.sites(overworld);
        var set = overworld.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.STRONGHOLDS).value();
        java.util.List<net.minecraft.world.level.ChunkPos> rings = set.placement() instanceof ConcentricRingsStructurePlacement p
                ? overworld.getChunkSource().getGeneratorState().getRingPositionsFor(p) : null;
        java.util.List<net.minecraft.world.level.ChunkPos> expected = sites.stream().map(s -> new net.minecraft.world.level.ChunkPos(s.chunkX(), s.chunkZ())).toList();
        boolean placed = rings != null && new java.util.HashSet<>(rings).equals(new java.util.HashSet<>(expected));
        out.append("end access: planned strongholds ").append(sites).append(", the game's stronghold chunks ").append(rings == null ? "none" : rings)
                .append(placed ? " (match)" : " (DIFFERENT)").append('\n');
        if (sites.isEmpty() || !placed) ok = false;
        var stronghold = structures.getOrThrow(BuiltinStructures.STRONGHOLD).value();
        var session = io.github.alexlacy.dominion.claims.Claims.session();
        for (var s : sites) {
            var start = overworld.getChunk(s.chunkX(), s.chunkZ()).getStartForStructure(stronghold);
            boolean valid = start != null && start.isValid();
            boolean portalRoom = valid && start.getPieces().stream().anyMatch(pc -> pc.getClass().getSimpleName().contains("PortalRoom"));
            var box = StrongholdSites.box(overworld, s);
            // The shaft: over the portal room. Elsewhere over the stronghold, wilderness rules as usual.
            var room = StrongholdSites.portalRoom(overworld, s);
            int rx = StrongholdSites.isNone(room) ? s.x() : (room.minX() + room.maxX()) / 2, rz = StrongholdSites.isNone(room) ? s.z() : (room.minZ() + room.maxZ()) / 2;
            int top = overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, rx, rz);
            BlockPos surface = new BlockPos(rx, top - 1, rz);
            BlockPos deep = new BlockPos(rx, StrongholdSites.isNone(room) ? box.minY() : room.minY() + 8, rz);
            int ox = StrongholdSites.isNone(room) ? box.maxX() + 40 : room.maxX() + 16;
            BlockPos away = new BlockPos(ox, overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, ox, rz) - 1, rz);
            boolean digSurface = io.github.alexlacy.dominion.Territory.canBreak(overworld, surface, null);
            boolean digDeep = io.github.alexlacy.dominion.Territory.canBreak(overworld, deep, null);
            boolean digAway = io.github.alexlacy.dominion.Territory.canBreak(overworld, away, null)
                    && !io.github.alexlacy.dominion.Territory.isClaimed(away);
            boolean land = plan.landness(s.x(), s.z()) > 0;
            boolean unclaimable = session != null && !session.survey().cell(session.layout().grid().cellOfBlock(s.x(), s.z())).claimable();
            // Every cell over the portal room is refused too (it can be 100 blocks from the site).
            var room = StrongholdSites.portalRoom(overworld, s);
            if (StrongholdSites.isNone(room)) unclaimable = false;
            else if (session != null) {
                var g = session.layout().grid();
                for (var c : java.util.List.of(g.cellOfBlock(room.minX(), room.minZ()), g.cellOfBlock(room.maxX(), room.maxZ()),
                        g.cellOfBlock(room.minX(), room.maxZ()), g.cellOfBlock(room.maxX(), room.minZ()))) {
                    if (!io.github.alexlacy.dominion.claims.Claims.overStronghold(overworld, c)) unclaimable = false;
                }
            }
            var eye = overworld.getChunkSource().getGenerator().findNearestMapStructure(overworld,
                    HolderSet.direct(structures.getOrThrow(BuiltinStructures.STRONGHOLD)), new BlockPos(s.x() + 300, 64, s.z() + 300), 100, false);
            boolean eyeFinds = eye != null && Math.abs(eye.getFirst().getX() - s.x()) < 64 && Math.abs(eye.getFirst().getZ() - s.z()) < 64;
            out.append(String.format("end access: stronghold at %d, %d: on land %b, generated %b, portal room %b, footprint %s, portal room and its cells unclaimable %b, "
                    + "dig from the surface %b, dig at its floor %b, dig 16 blocks off the shaft %b, located from 400 blocks away %b%n",
                    s.x(), s.z(), land, valid, portalRoom, box, unclaimable, digSurface, digDeep, digAway, eyeFinds));
            if (!land || !valid || !portalRoom || !unclaimable || !digSurface || !digDeep || digAway || !eyeFinds) ok = false;
        }
        return ok;
    }
}
