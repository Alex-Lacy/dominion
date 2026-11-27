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
        var set = overworld.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.STRONGHOLDS).value();
        if (set.placement() instanceof ConcentricRingsStructurePlacement rings) {
            var positions = overworld.getChunkSource().getGeneratorState().getRingPositionsFor(rings);
            int onLand = 0, shown = 0;
            StringBuilder list = new StringBuilder();
            double r = plan.continentRadius();
            for (var c : positions == null ? java.util.List.<net.minecraft.world.level.ChunkPos>of() : positions) {
                int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
                boolean land = plan.landness(x, z) > 0;
                if (land) onLand++;
                if (shown++ < 8) list.append(String.format(" %d,%d%s", x, z, land ? "(land)" : "(sea)"));
            }
            out.append(String.format("end access: %d strongholds, %d under land; continent radius %.0f; first:%s%n",
                    positions == null ? 0 : positions.size(), onLand, r, list));
        } else {
            out.append("end access: strongholds aren't placed in rings in this version\n");
        }
        return ok;
    }
}
