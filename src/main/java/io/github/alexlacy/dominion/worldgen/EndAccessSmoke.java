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
        // and claimable: unclaimed it's ordinary wilderness (nobody may dig to it), and whoever claims it digs the shaft.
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
            // Unclaimed, the land over the portal room is ordinary wilderness: no one may dig down. Whoever claims it may,
            // like any other land of theirs (they can guard or charge for the End).
            var shaft = StrongholdSites.portalRoom(overworld, s);
            boolean hasShaft = !StrongholdSites.isNone(shaft);
            int rx = hasShaft ? (shaft.minX() + shaft.maxX()) / 2 : s.x(), rz = hasShaft ? (shaft.minZ() + shaft.maxZ()) / 2 : s.z();
            int top = overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, rx, rz);
            // Above the room whatever the heightmap says (it can read empty for a chunk not fully generated yet).
            BlockPos surface = new BlockPos(rx, Math.max(top - 1, hasShaft ? shaft.maxY() + 12 : box.maxY() + 12), rz);
            BlockPos deep = new BlockPos(rx, hasShaft ? shaft.minY() + 8 : box.minY(), rz);
            int ox = hasShaft ? shaft.maxX() + 16 : box.maxX() + 40;
            BlockPos away = new BlockPos(ox, overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, ox, rz) - 1, rz);
            var stranger = net.neoforged.neoforge.common.util.FakePlayerFactory.get(overworld,
                    new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("dominion-end-stranger".getBytes()), "end_stranger"));
            var owner = java.util.UUID.nameUUIDFromBytes("dominion-end-owner".getBytes());
            // Claim the shaft's cell for someone else, as a player might, then check a stranger can still dig it.
            var realMap = io.github.alexlacy.dominion.Territory.claims();
            var grid = io.github.alexlacy.dominion.Territory.grid();
            var test = new io.github.alexlacy.dominion.core.ClaimMap();
            test.forceClaim(owner, grid.cellOfBlock(rx, rz));
            test.forceClaim(owner, grid.cellOfBlock(ox, rz));
            boolean digSurface, digDeep, digAway, useInShaft, wildSurface, wildDeep, wildUse, ownSurface, ownDeep;
            var mine = new io.github.alexlacy.dominion.core.ClaimMap();
            mine.forceClaim(stranger.getUUID(), grid.cellOfBlock(rx, rz));
            io.github.alexlacy.dominion.Territory.bind(mine, grid);
            try {
                ownSurface = io.github.alexlacy.dominion.Territory.canBreak(overworld, surface, stranger);
                ownDeep = io.github.alexlacy.dominion.Territory.canBreak(overworld, deep, stranger);
            } finally {
                io.github.alexlacy.dominion.Territory.bind(realMap, grid);
            }
            var wild = new io.github.alexlacy.dominion.core.ClaimMap();
            io.github.alexlacy.dominion.Territory.bind(wild, grid);
            try {
                wildSurface = io.github.alexlacy.dominion.Territory.canBreak(overworld, surface, stranger);
                wildDeep = io.github.alexlacy.dominion.Territory.canBreak(overworld, deep, stranger);
                wildUse = io.github.alexlacy.dominion.Territory.canUse(overworld, deep, stranger);
            } finally {
                io.github.alexlacy.dominion.Territory.bind(realMap, grid);
            }
            io.github.alexlacy.dominion.Territory.bind(test, grid);
            try {
                digSurface = io.github.alexlacy.dominion.Territory.canBreak(overworld, surface, stranger);
                digDeep = io.github.alexlacy.dominion.Territory.canBreak(overworld, deep, stranger);
                digAway = io.github.alexlacy.dominion.Territory.canBreak(overworld, away, stranger);
                useInShaft = io.github.alexlacy.dominion.Territory.canUse(overworld, deep, stranger);
            } finally {
                io.github.alexlacy.dominion.Territory.bind(realMap, grid);
            }
            boolean land = plan.landness(s.x(), s.z()) > 0;
            boolean claimable = session != null && session.survey().cell(grid.cellOfBlock(rx, rz)).claimable();
            var eye = overworld.getChunkSource().getGenerator().findNearestMapStructure(overworld,
                    HolderSet.direct(structures.getOrThrow(BuiltinStructures.STRONGHOLD)), new BlockPos(s.x() + 300, 64, s.z() + 300), 100, false);
            boolean eyeFinds = eye != null && Math.abs(eye.getFirst().getX() - s.x()) < 64 && Math.abs(eye.getFirst().getZ() - s.z()) < 64;
            out.append(String.format("end access: stronghold at %d, %d: on land %b, generated %b, portal room %b, footprint %s, its land claimable %b; "
                    + "unclaimed (wilderness), a stranger may dig the shaft from the surface (y %d) %b, at its floor %b, open doors in it %b; "
                    + "claimed by them: surface %b, floor %b; "
                    + "claimed by someone else (the owner controls the End): surface %b, floor %b, doors %b, 16 blocks off %b; located from 400 blocks away %b%n",
                    s.x(), s.z(), land, valid, portalRoom, box, claimable, surface.getY(), wildSurface, wildDeep, wildUse, ownSurface, ownDeep, digSurface, digDeep, useInShaft, digAway, eyeFinds));
            if (!land || !valid || !portalRoom || !claimable || wildSurface || wildDeep || !ownSurface || !ownDeep
                    || digSurface || digDeep || useInShaft || digAway || !eyeFinds) ok = false;
        }
        return ok;
    }
}
