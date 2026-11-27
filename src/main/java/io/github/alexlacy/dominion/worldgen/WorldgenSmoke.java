package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.MapRenderer;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Headless check of a real Dominion world, run in CI with -Ddominion.smoke=true: renders the map the game
 * actually generates, compares land and sea with the plan, generates chunks and counts ore, writes
 * dominion-smoke.txt and dominion-map.png, then stops the server.
 */
public final class WorldgenSmoke {
    private WorldgenSmoke() {}

    public static boolean enabled() {
        return Boolean.getBoolean("dominion.smoke");
    }

    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        StringBuilder report = new StringBuilder();
        boolean ok = true;
        try {
            ok = run(server, report);
        } catch (Throwable t) {
            ok = false;
            report.append("EXCEPTION ").append(t).append('\n');
            for (StackTraceElement e : t.getStackTrace()) report.append("  at ").append(e).append('\n');
        }
        report.append(ok ? "SMOKE RESULT: PASS\n" : "SMOKE RESULT: FAIL\n");
        try (PrintWriter w = new PrintWriter(new File("dominion-smoke.txt"), "UTF-8")) {
            w.print(report);
        } catch (Exception e) {
            Dominion.LOGGER.error("could not write smoke report", e);
        }
        Dominion.LOGGER.info("=====SMOKE-START=====\n{}=====SMOKE-END=====", report);
        server.halt(false);
    }

    private static boolean run(MinecraftServer server, StringBuilder out) throws Exception {
        ServerLevel level = server.overworld();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        ContinentPlan plan = ActivePlan.get();
        out.append("biome source: ").append(generator.getBiomeSource().getClass().getName()).append('\n');
        out.append("seed: ").append(level.getSeed()).append('\n');
        if (generator.getBiomeSource() instanceof DominionBiomeSource src) {
            out.append("players: ").append(src.players()).append(", region size ").append(src.config().regionSizeBlocks())
                    .append(", continent ").append(plan == null ? 0 : Math.round(2 * plan.continentRadius())).append(" blocks across\n");
        }
        if (plan == null || !(generator.getBiomeSource() instanceof DominionBiomeSource source)) {
            out.append("no Dominion plan active\n");
            return false;
        }
        boolean ok = true;

        // 1. Every biome the plan can return resolves to a real biome.
        for (String id : ContinentPlan.possibleBiomes(plan.config())) {
            if (!source.contains(id)) {
                out.append("MISSING biome in tag: ").append(id).append('\n');
                ok = false;
            }
        }

        // 2. Map of what the game generates: biome from the source, sea where the terrain is below sea level.
        RandomState random = level.getChunkSource().randomState();
        int seaLevel = generator.getSeaLevel();
        int half = (int) Math.ceil(plan.borderSide() / 2);
        int step = Math.max(4, (int) Math.ceil(plan.borderSide() / 400.0));
        int size = 2 * half / step;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        int agree = 0, samples = 0, wrongBiome = 0;
        for (int px = 0; px < size; px++) {
            for (int pz = 0; pz < size; pz++) {
                int x = -half + px * step, z = -half + pz * step;
                String biome = source.getNoiseBiome(x >> 2, 16, z >> 2).getRegisteredName();
                if (!biome.equals(plan.biomeAt((x & ~3) + 2, (z & ~3) + 2))) wrongBiome++;
                int height = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                boolean gameLand = height >= seaLevel;
                boolean planLand = plan.landness(x, z) > 0;
                double l = plan.landness(x, z);
                if (Math.abs(l) > 0.08) {
                    samples++;
                    if (gameLand == planLand) agree++;
                }
                int c = MapRenderer.colour(biome);
                if (!gameLand && !biome.contains("ocean")) c = 0x3060C0;
                if (gameLand && biome.contains("ocean")) c = 0xC8B070;
                img.setRGB(px, pz, c);
            }
        }
        ImageIO.write(img, "png", new File("dominion-map.png"));
        double agreement = samples == 0 ? 0 : agree / (double) samples;
        out.append(String.format("land/sea agreement with plan (away from coasts): %.1f%% of %d samples%n", 100 * agreement, samples));
        out.append("biome mismatches vs plan: ").append(wrongBiome).append('\n');
        if (agreement < 0.9) ok = false;
        if (wrongBiome > 0) ok = false;

        // 2a. Rivers, beaches, caves and terrain height per kind of region, through the game's own resolver.
        var resolver = source.createUncachedResolver(random);
        Map<String, Integer> special = new TreeMap<>();
        for (int px = 0; px < size; px += 2) {
            for (int pz = 0; pz < size; pz += 2) {
                int x = -half + px * step, z = -half + pz * step;
                if (plan.landness(x, z) <= 0) continue;
                int top = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                for (int y : new int[] {top - 2, 0, -40}) {
                    String b = resolver.getNoiseBiome(x >> 2, y >> 2, z >> 2).getRegisteredName();
                    if (b.contains("river") || b.contains("beach") || b.contains("shore") || b.contains("caves") || b.contains("deep_dark")) {
                        special.merge(b, 1, Integer::sum);
                    }
                }
            }
        }
        out.append("rivers, beaches and caves sampled: ").append(special).append('\n');
        for (String need : new String[] {"minecraft:river", "minecraft:beach", "minecraft:lush_caves", "minecraft:dripstone_caves", "minecraft:deep_dark"}) {
            if (!special.containsKey(need)) {
                out.append("MISSING ").append(need).append('\n');
                ok = false;
            }
        }
        Map<io.github.alexlacy.dominion.planner.Terrain, int[]> heights = new TreeMap<>();
        for (var r : plan.regions()) {
            int sum = 0, n = 0;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int x = (int) r.x() + dx * 24, z = (int) r.z() + dz * 24;
                    sum += generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                    n++;
                }
            }
            int[] acc = heights.computeIfAbsent(r.terrain(), k -> new int[2]);
            acc[0] += sum / n;
            acc[1]++;
        }
        StringBuilder hs = new StringBuilder();
        heights.forEach((k, v) -> hs.append(k).append('=').append(v[0] / v[1]).append(' '));
        out.append("mean ground height near region centres by terrain: ").append(hs).append('\n');
        int[] peaks = heights.get(io.github.alexlacy.dominion.planner.Terrain.PEAKS), flat = heights.get(io.github.alexlacy.dominion.planner.Terrain.FLAT);
        if (peaks != null && flat != null && peaks[0] / peaks[1] < flat[0] / flat[1] + 40) {
            out.append("peaks are not clearly higher than flat regions\n");
            ok = false;
        }

        // 2b. What the /dominion commands rely on: every region can be found, every ore has a vein to jump to.
        int found = 0, centred = 0;
        java.util.List<io.github.alexlacy.dominion.planner.Region> all = new java.util.ArrayList<>(plan.regions());
        all.addAll(plan.islands());
        for (var r : all) {
            var hit = DominionCommands.findRegion(plan, DominionCommands.shortName(r.biome()));
            if (hit != null) found++;
            if (plan.biomeAt(r.x(), r.z()).equals(r.biome())) centred++;
        }
        out.append("regions findable by /dominion tp: ").append(found).append('/').append(all.size())
                .append(", centre inside own biome: ").append(centred).append('\n');
        if (found != all.size() || centred < all.size() * 0.85) ok = false;
        for (String ore : plan.veinChunks().keySet()) {
            if (DominionCommands.veinChunk(plan, ore, 1) == null) {
                out.append("no vein to jump to for ").append(ore).append('\n');
                ok = false;
            }
        }
        PlanMap.write(plan, new File("dominion-plan-map.png").toPath());

        // 3. Generate some chunks and count ore: none outside planned veins, plenty inside one.
        Map<String, Integer> plainOres = new TreeMap<>();
        int plainChunks = 0;
        int halfChunks = (int) (plan.borderSide() / 2 / 16);
        int stride = Math.max(2, halfChunks / 6);
        for (int cx = -halfChunks; cx <= halfChunks && plainChunks < 24; cx += stride) {
            for (int cz = -halfChunks; cz <= halfChunks && plainChunks < 24; cz += stride) {
                if (nearVein(plan, cx, cz) || plan.landness(cx * 16 + 8, cz * 16 + 8) <= 0) continue;
                countOres(level.getChunk(cx, cz), plainOres);
                plainChunks++;
            }
        }
        out.append("ore in ").append(plainChunks).append(" chunks away from veins: ").append(plainOres).append('\n');
        if (!plainOres.isEmpty() || plainChunks < 5) ok = false;

        // 4. Whole veins: ore blocks in each, and none near the ground or seabed.
        for (Map.Entry<String, java.util.Set<Long>> e : plan.veinChunks().entrySet()) {
            long[] v = DominionCommands.veinChunk(plan, e.getKey(), 1);
            OreVeinPiece.Shape shape = OreVeinStructure.shapeIn(level, plan, e.getKey(), (int) v[0], (int) v[1]);
            var box = shape.box();
            Map<String, Integer> ores = new TreeMap<>();
            int nearSurface = 0;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
                for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                    ChunkAccess chunk = level.getChunk(cx, cz);
                    for (int x = Math.max(box.minX(), cx << 4); x <= Math.min(box.maxX(), (cx << 4) + 15); x++) {
                        for (int z = Math.max(box.minZ(), cz << 4); z <= Math.min(box.maxZ(), (cz << 4) + 15); z++) {
                            int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
                            for (int y = box.minY(); y <= box.maxY(); y++) {
                                BlockState s = chunk.getBlockState(pos.set(x, y, z));
                                if (isOre(s)) {
                                    ores.merge(s.getBlock().getDescriptionId().replace("block.minecraft.", ""), 1, Integer::sum);
                                    if (y > ground - 4) nearSurface++;
                                }
                            }
                        }
                    }
                }
            }
            int total = ores.values().stream().mapToInt(Integer::intValue).sum();
            int target = OreVeinStructure.spec(plan, e.getKey()).oreBlocks();
            out.append(String.format("vein %s (%d planned, radius %d): first one centred %d %d %d has %d ore blocks (target %d, %.0f%%) %s, %d near the surface%n",
                    e.getKey(), e.getValue().size(), shape.radius(), shape.x(), shape.y(), shape.z(), total, target, 100.0 * total / target, ores, nearSurface));
            if (total < 0.5 * target || total > 1.5 * target || nearSurface > 0) ok = false;
            if (e.getKey().equals("iron")) {
                int left = DominionCommands.strip(level, shape.box().minX(), shape.box().minY(), shape.box().minZ(),
                        shape.box().maxX(), shape.box().maxY(), shape.box().maxZ());
                out.append("/dominion strip on that iron vein left ").append(left).append(" ore blocks\n");
                BlockPos centre = new BlockPos(shape.x(), shape.y(), shape.z());
                int lit = DominionCommands.lightUp(level, centre, 24, true), unlit = DominionCommands.lightUp(level, centre, 24, false);
                out.append("/dominion light placed ").append(lit).append(" and light clear removed ").append(unlit).append('\n');
                if (lit == 0 || lit != unlit) ok = false;
                if (left != total) ok = false;
            }
        }
        return ok;
    }

    private static boolean nearVein(ContinentPlan plan, int cx, int cz) {
        for (java.util.Set<Long> set : plan.veinChunks().values()) {
            for (long c : set) {
                int reach = 2 + plan.config().veins().stream().mapToInt(v -> v.radius()).max().orElse(96) / 16;
                if (Math.abs(ContinentPlan.unpackX(c) - cx) <= reach && Math.abs(ContinentPlan.unpackZ(c) - cz) <= reach) return true;
            }
        }
        return false;
    }

    private static void countOres(ChunkAccess chunk, Map<String, Integer> counts) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = chunk.getMinY(); y < chunk.getMaxY(); y++) {
                    BlockState s = chunk.getBlockState(pos.set(minX + x, y, minZ + z));
                    if (isOre(s)) counts.merge(s.getBlock().getDescriptionId(), 1, Integer::sum);
                }
            }
        }
    }

    static boolean isOre(BlockState s) {
        return s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE) || s.is(Blocks.IRON_ORE) || s.is(Blocks.DEEPSLATE_IRON_ORE)
                || s.is(Blocks.COPPER_ORE) || s.is(Blocks.DEEPSLATE_COPPER_ORE) || s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE)
                || s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_REDSTONE_ORE) || s.is(Blocks.LAPIS_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE)
                || s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE) || s.is(Blocks.EMERALD_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE)
                || s.is(Blocks.RAW_IRON_BLOCK) || s.is(Blocks.RAW_COPPER_BLOCK);
    }
}
