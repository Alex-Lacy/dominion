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
        // Tiny worlds (regions under 128 blocks) are narrow compared with vanilla's terrain blending, so coasts and
        // swamp lowlands cover more of the map; they get a lower bar.
        if (agreement < (plan.config().regionSizeBlocks() < 128 ? 0.82 : 0.9)) ok = false;
        if (wrongBiome > 0) ok = false;

        // 2a. Rivers, beaches, caves and terrain height per kind of region, through the game's own resolver.
        var resolver = source.createUncachedResolver(random);
        Map<String, Integer> special = new TreeMap<>();
        for (int px = 0; px < size; px += 2) {
            for (int pz = 0; pz < size; pz += 2) {
                int x = -half + px * step, z = -half + pz * step;
                if (plan.landness(x, z) <= 0) continue;
                int top = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                for (int y : new int[] {top - 2, 0, -20, -40}) {
                    String b = resolver.getNoiseBiome(x >> 2, y >> 2, z >> 2).getRegisteredName();
                    if (b.contains("river") || b.contains("beach") || b.contains("shore") || b.contains("caves") || b.contains("deep_dark")) {
                        special.merge(b, 1, Integer::sum);
                    }
                }
            }
        }
        out.append("rivers, beaches and caves sampled: ").append(special).append('\n');
        for (String need : new String[] {"minecraft:river", "minecraft:beach", "minecraft:lush_caves", "minecraft:dripstone_caves", "minecraft:deep_dark", "minecraft:sulfur_caves"}) {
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
        // Tiny regions (one or two players on a small map) are too narrow for full mountains; only check real ones.
        boolean bigRegions = plan.config().regionSizeBlocks() >= 128;
        if (bigRegions && peaks != null && flat != null && peaks[0] / peaks[1] < flat[0] / flat[1] + 40) {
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

        // 4. Whole veins: the ore in up to three veins of each type against the economy target, and none near the
        // ground or seabed.
        for (Map.Entry<String, java.util.Set<Long>> e : plan.veinChunks().entrySet()) {
            String ore = e.getKey();
            int target = OreVeinStructure.spec(plan, ore).oreBlocks();
            int measured = 0, sum = 0, weakest = Integer.MAX_VALUE;
            StringBuilder each = new StringBuilder();
            for (int n = 1; n <= Math.min(3, e.getValue().size()); n++) {
                long[] v = DominionCommands.veinChunk(plan, ore, n);
                if (v == null) break;
                OreVeinPiece.Shape shape = OreVeinStructure.shapeIn(level, plan, ore, (int) v[0], (int) v[1]);
                int[] counts = countVein(level, shape, ore);
                int total = counts[0], nearSurface = counts[1];
                measured++;
                sum += total;
                weakest = Math.min(weakest, total);
                each.append(String.format(" #%d at %d %d %d: %d (%.0f%%)%s", n, shape.x(), shape.y(), shape.z(), total,
                        100.0 * total / target, nearSurface > 0 ? ", " + nearSurface + " NEAR SURFACE" : ""));
                if (OreVeinPiece.MIXED.containsKey(ore) && total > 0) {
                    // The emerald heart: about 45% of the mixed vein's ore is emerald.
                    double em = counts[2] / (double) total;
                    each.append(String.format(" [%s %.0f%%]", OreVeinPiece.MIXED.get(ore), 100 * em));
                    if (total >= 0.25 * target && (em < 0.3 || em > 0.6)) ok = false;
                }
                if (nearSurface > 0) ok = false;
                if (total < 0.25 * target) each.append(" [").append(whyEmpty(level, shape)).append(']');
                if (n == 1 && ore.equals("iron")) {
                    var box = shape.box();
                    int left = DominionCommands.strip(level, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
                    out.append("/dominion strip on the first iron vein left ").append(left).append(" ore blocks (of ").append(total).append(")\n");
                    BlockPos centre = new BlockPos(shape.x(), shape.y(), shape.z());
                    int lit = DominionCommands.lightUp(level, centre, 24, true), unlit = DominionCommands.lightUp(level, centre, 24, false);
                    out.append("/dominion light placed ").append(lit).append(" and light clear removed ").append(unlit).append('\n');
                    if (lit == 0 || lit != unlit) ok = false;
                    if (left < total) ok = false;
                }
            }
            double share = measured == 0 ? 0 : sum / (double) (measured * target);
            out.append(String.format("vein %s (%d planned, radius %d, target %d each): measured %d, average %.0f%%;%s%n",
                    ore, e.getValue().size(), OreVeinStructure.spec(plan, ore).radius(), target, measured, 100 * share, each));
            if (measured == 0 || share < 0.6 || share > 1.4 || weakest < 0.25 * target) ok = false;
        }
        // Tin (the dev stand-in here): a new world with a tin mod gets a tin vein; without one, none.
        boolean tinVein = !plan.veinChunks().getOrDefault("tin", java.util.Set.of()).isEmpty();
        out.append("tin: mod present ").append(TinOre.present()).append(", dev stand-in ").append(TinOre.devStandIn())
                .append(", tin veins ").append(plan.veinChunks().getOrDefault("tin", java.util.Set.of()).size()).append('\n');
        if (tinVein != TinOre.present()) ok = false;
        ok &= checkClaims(level, plan, out);
        ok &= checkScarcity(level, plan, out);
        ok &= checkWildHomes(level, plan, out);
        ok &= checkFreezing(level, plan, out);
        ok &= io.github.alexlacy.dominion.border.BorderSmoke.run(level, out);
        ok &= EndAccessSmoke.run(level, plan, out);
        ok &= ExplosionSmoke.run(level, out);
        ok &= checkPregen(level, plan, out);
        ok &= checkCrowding(level, out);
        ok &= io.github.alexlacy.dominion.border.GriefSmoke.run(level, out);
        ok &= checkAncientCity(level, plan, out);
        // Reported, not required yet: the 1-player test world is small and may lack some structures.
        StringBuilder audit = new StringBuilder();
        boolean auditOk = AdvancementAudit.run(level, plan, audit);
        out.append(audit).append("advancements: ").append(auditOk ? "every world-dependent need found" : "some needs MISSING (see above)").append('\n');
        ok &= io.github.alexlacy.dominion.mobs.TokenMobSmoke.run(level, plan, out);
        ok &= checkPlaytestLog(out);
        return ok;
    }

    /**
     * The guaranteed ancient city: generated at the plan's site, under deep dark, with its chests counted and opened
     * so the echo shard supply per city is known (vanilla rolls them; the spec guessed about 12).
     */
    private static boolean checkAncientCity(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        int[] site = plan.ancientCity();
        if (site == null) {
            out.append("ancient city: the plan has no mountain or peak region for one\n");
            return false;
        }
        var region = plan.ancientCityRegion();
        var structure = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                .getOrThrow(net.minecraft.world.level.levelgen.structure.BuiltinStructures.ANCIENT_CITY).value();
        var start = level.getChunk(site[0] >> 4, site[1] >> 4).getStartForStructure(structure);
        boolean valid = start != null && start.isValid();
        String below = level.getChunkSource().getGenerator().getBiomeSource() instanceof DominionBiomeSource src
                ? src.createUncachedResolver(level.getChunkSource().randomState()).getNoiseBiome(site[0] >> 2, -27 >> 2, site[1] >> 2).getRegisteredName() : "?";
        int chests = 0, shards = 0;
        if (valid) {
            var box = start.getBoundingBox();
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
                for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                    var chunk = level.getChunk(cx, cz);
                    for (var e : chunk.getBlockEntities().entrySet()) {
                        if (!box.isInside(e.getKey()) || !(e.getValue() instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity c)) continue;
                        if (c.getLootTable() == null) continue;
                        chests++;
                        c.unpackLootTable(null);
                        for (int i = 0; i < c.getContainerSize(); i++) {
                            var st = c.getItem(i);
                            if (st.is(net.minecraft.world.item.Items.ECHO_SHARD)) shards += st.getCount();
                        }
                    }
                }
            }
        }
        out.append(String.format("ancient city: guaranteed under %s at %d, %d (deep dark below: %s): generated %b, %d loot chests, %d echo shards%n",
                region == null ? "?" : region.biome(), site[0], site[1], below, valid, chests, shards));
        return valid && below.equals("minecraft:deep_dark") && chests > 0;
    }

    /**
     * Claims in this world: the layout, founding with the stone's own logic, the gap between territories,
     * a priced claim paid from a (fake) player's inventory, protection, and the saved text round trip.
     */
    private static boolean checkClaims(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        boolean ok = true;
        var session = io.github.alexlacy.dominion.claims.Claims.session();
        if (session == null) {
            out.append("claims: no session in a Dominion world\n");
            return false;
        }
        var l = session.layout();
        out.append(String.format("claims: cells %d x %d chunks, %d claimable, fair share %.0f, founding gap %d cells, base price %.2f VP%n",
                l.cellChunks(), l.cellChunks(), l.claimableCells(), l.fairShare(), l.foundingGapCells(), session.quotes().p0()));
        if (l.fairShare() < 50 || l.fairShare() > 200) ok = false;

        // Every tribute item is a real item that stacks (a price of 9 unstackable buckets would be miserable).
        java.util.List<String> badItems = new java.util.ArrayList<>();
        for (var biome : io.github.alexlacy.dominion.claims.Claims.economy().biomes().values()) {
            for (String id : biome.tribute()) {
                var item = io.github.alexlacy.dominion.claims.Claims.item(id);
                if (item == net.minecraft.world.item.Items.AIR) badItems.add(id + " (no such item)");
                else if (new net.minecraft.world.item.ItemStack(item).getMaxStackSize() < 16) badItems.add(id + " (stacks to " + new net.minecraft.world.item.ItemStack(item).getMaxStackSize() + ")");
            }
        }
        out.append("claims: tribute items that don't exist or barely stack: ").append(badItems.isEmpty() ? "none" : String.join(", ", new java.util.TreeSet<>(badItems))).append('\n');
        if (!badItems.isEmpty()) ok = false;

        // Two founders: A at the first good region centre, B too close (refused), then B far enough away.
        var grid = l.grid();
        java.util.List<io.github.alexlacy.dominion.planner.Region> spots = new java.util.ArrayList<>();
        for (var r : plan.regions()) {
            var info = session.survey().cell(grid.cellOfBlock((int) r.x(), (int) r.z()));
            if (info.claimable() && info.landShare() >= 0.9 && !io.github.alexlacy.dominion.claims.Claims.tooRich(grid.cellOfBlock((int) r.x(), (int) r.z()))) spots.add(r);
        }
        // How many land cells would start with two vein centres in their 3 x 3 block (none, with spaced veins).
        int rich = 0, land = 0;
        for (var r : plan.regions()) {
            var rc = grid.cellOfBlock((int) r.x(), (int) r.z());
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                var c = new io.github.alexlacy.dominion.core.CellPos(rc.x() + dx, rc.z() + dz);
                if (!session.survey().cell(c).claimable()) continue;
                land++;
                if (io.github.alexlacy.dominion.claims.Claims.tooRich(c)) rich++;
            }
        }
        out.append(String.format("claims: %d of %d land cells near region centres would start with two ore veins (should be 0: veins are spaced 3 cells apart)%n", rich, land));
        if (rich > 0 && l.players() > 1) ok = false; // a one-player world may be too small to space every vein
        if (spots.size() < 2) {
            out.append("claims: fewer than two land region centres to found on\n");
            return false;
        }
        var a = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("dominion-smoke-a".getBytes()), "smoke_a"));
        var b = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("dominion-smoke-b".getBytes()), "smoke_b"));
        var home = spots.get(0);
        BlockPos homePos = new BlockPos((int) home.x(), 64, (int) home.z());
        String foundA = io.github.alexlacy.dominion.claims.Claims.found(a, homePos);
        String tooClose = io.github.alexlacy.dominion.claims.Claims.found(b, homePos.offset(l.cellBlocks() * 2, 0, 0));
        String foundB = "no region centre far enough from A";
        int gapB = io.github.alexlacy.dominion.claims.Claims.foundingGap() + 1;
        for (var r : spots) {
            var c = grid.cellOfBlock((int) r.x(), (int) r.z());
            if (c.chebyshevDistance(grid.cellOfBlock(homePos.getX(), homePos.getZ())) > gapB) {
                foundB = io.github.alexlacy.dominion.claims.Claims.found(b, new BlockPos((int) r.x(), 64, (int) r.z()));
                if (foundB == null) break; // else try the next spot (this one may be over the stronghold)
            }
        }
        if (foundB != null) {
            // A small world may have no region centre that far from A: try any land cell far enough.
            var homeCell = grid.cellOfBlock(homePos.getX(), homePos.getZ());
            int tries = 0;
            search:
            for (int d = gapB + 1; d <= 40; d++) {
                for (int dx = -d; dx <= d; dx++) {
                    for (int dz = -d; dz <= d; dz += (Math.abs(dx) == d ? 1 : 2 * d)) {
                        var c = new io.github.alexlacy.dominion.core.CellPos(homeCell.x() + dx, homeCell.z() + dz);
                        var info = session.survey().cell(c);
                        if (!info.claimable() || info.landShare() < 0.9 || io.github.alexlacy.dominion.claims.Claims.tooRich(c)) continue;
                        int cb = l.cellBlocks();
                        foundB = io.github.alexlacy.dominion.claims.Claims.found(b, new BlockPos(c.x() * cb + cb / 2, 64, c.z() * cb + cb / 2));
                        if (foundB == null || ++tries >= 30) break search;
                    }
                }
            }
        }
        var map = session.state().map();
        out.append("claims: A founded in ").append(io.github.alexlacy.dominion.claims.Claims.shortName(home.biome())).append(": ")
                .append(foundA == null ? "ok, " + map.cellsOf(a.getUUID()).size() + " cells" : foundA)
                .append("; B next to A: ").append(tooClose == null ? "ALLOWED" : "refused (" + tooClose + ")")
                .append("; B elsewhere: ").append(foundB == null ? "ok" : foundB).append('\n');
        if (foundA != null || map.cellsOf(a.getUUID()).size() != 9 || tooClose == null || foundB != null) ok = false;

        // A buys the cell two to the east of the founding centre (edge-adjacent to the 3 x 3 block).
        var centre = grid.cellOfBlock(homePos.getX(), homePos.getZ());
        var next = new io.github.alexlacy.dominion.core.CellPos(centre.x() + 2, centre.z());
        var q = io.github.alexlacy.dominion.claims.Claims.quote(a, next);
        String before = io.github.alexlacy.dominion.claims.Claims.pay(a, next);
        for (var slot : q.slots()) {
            var item = io.github.alexlacy.dominion.claims.Claims.item(slot.item());
            int max = new net.minecraft.world.item.ItemStack(item).getMaxStackSize();
            for (int left = slot.qty(); left > 0; left -= max) {
                a.getInventory().add(new net.minecraft.world.item.ItemStack(item, Math.min(max, left)));
            }
        }
        java.util.List<String> missing = io.github.alexlacy.dominion.claims.Claims.missing(a.getInventory(), q);
        String paid = io.github.alexlacy.dominion.claims.Claims.pay(a, next);
        int left = 0;
        for (var slot : q.slots()) left += io.github.alexlacy.dominion.claims.Claims.count(a.getInventory(), io.github.alexlacy.dominion.claims.Claims.item(slot.item()));
        out.append(String.format("claims: claim 1 for A costs %.1f VP: %s; without the items: %s; with them: %s, %d cells, %d price items left%n",
                q.vp(), io.github.alexlacy.dominion.claims.ClaimCommands.items(q), before == null ? "PAID" : "refused",
                paid == null ? "paid" : paid + " (missing " + missing + ")", map.cellsOf(a.getUUID()).size(), left));
        if (!q.ok() || before == null || paid != null || map.cellsOf(a.getUUID()).size() != 10 || left != 0) ok = false;
        if (q.vp() < 1 || q.vp() > 12) ok = false;
        if (!checkClaimTable(level, a, homePos, centre, out)) ok = false;
        if (!checkAltar(level, a, homePos, l.cellBlocks(), out)) ok = false;
        {
            // Territory outline: none in the middle of A's 3 x 3, some at an edge of A's land (a cell of A's
            // whose west neighbour isn't A's).
            int cb = l.cellBlocks();
            int midX = centre.x() * cb + cb / 2, midZ = centre.z() * cb + cb / 2;
            a.setPos(midX + 0.5, 70, midZ + 0.5);
            int middle = io.github.alexlacy.dominion.claims.TerritoryOutline.motesFor(a);
            var mine = session.state().map().cellsOf(a.getUUID());
            var edgeCell = mine.stream().filter(c -> !mine.contains(new io.github.alexlacy.dominion.core.CellPos(c.x() - 1, c.z())))
                    .min(java.util.Comparator.comparingInt(io.github.alexlacy.dominion.core.CellPos::x)).orElse(centre);
            int ex = edgeCell.x() * cb, ez = edgeCell.z() * cb + cb / 2;
            for (int dx = -24; dx <= 24; dx += 16) for (int dz = -24; dz <= 24; dz += 16) level.getChunkAt(new BlockPos(ex + dx, 0, ez + dz));
            a.setPos(ex + 2.5, 70, ez + 0.5);
            int edge = io.github.alexlacy.dominion.claims.TerritoryOutline.motesFor(a);
            out.append("outline: border blocks drawn in the middle of A's land: ").append(middle).append(", at its west edge: ").append(edge).append('\n');
            if (middle != 0 || edge < 4) ok = false;
        }
        {
            // Map sync: every claimed cell is covered by the rectangles sent to minimaps and web maps.
            var t = io.github.alexlacy.dominion.claims.TerritorySync.snapshot();
            int cells = 0;
            for (var area : t.areas()) cells += (area.x1() - area.x0() + 1) * (area.z1() - area.z0() + 1);
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            io.github.alexlacy.dominion.claims.TerritoryPayload.CODEC.encode(buf, t);
            boolean same = io.github.alexlacy.dominion.claims.TerritoryPayload.CODEC.decode(buf).equals(t);
            int claimed = session.state().map().all().size();
            out.append("map sync: ").append(t.areas().size()).append(" rectangles cover ").append(cells).append(" of ")
                    .append(claimed).append(" claimed cells, ").append(buf.writerIndex()).append(" bytes, codec ").append(same ? "ok" : "MISMATCH").append('\n');
            if (cells != claimed || !same || t.areas().isEmpty()) ok = false;
        }

        // Protection: B can't build in A's land; A can.
        BlockPos inA = new BlockPos(homePos.getX(), 64, homePos.getZ());
        boolean bBuilds = io.github.alexlacy.dominion.Territory.canBuild(inA, b), aBuilds = io.github.alexlacy.dominion.Territory.canBuild(inA, a);
        out.append("claims: in A's land, A may build: ").append(aBuilds).append(", B may build: ").append(bBuilds).append('\n');
        if (!aBuilds || bBuilds) ok = false;

        // Chests and doors, animals, and PvP by zone.
        boolean bUses = io.github.alexlacy.dominion.Territory.canUse(level, inA, b), aUses = io.github.alexlacy.dominion.Territory.canUse(level, inA, a);
        var cow = new net.minecraft.world.entity.animal.cow.Cow(net.minecraft.world.entity.EntityTypes.COW, level);
        cow.setPos(inA.getX() + 0.5, inA.getY(), inA.getZ() + 0.5);
        a.setPos(inA.getX() + 0.5, inA.getY(), inA.getZ() + 0.5);
        b.setPos(inA.getX() + 1.5, inA.getY(), inA.getZ() + 0.5);
        boolean bHurtsCow = io.github.alexlacy.dominion.Territory.canHurt(level, cow, b), aHurtsCow = io.github.alexlacy.dominion.Territory.canHurt(level, cow, a);
        boolean bHurtsA = io.github.alexlacy.dominion.Territory.canHurt(level, a, b), aHurtsB = io.github.alexlacy.dominion.Territory.canHurt(level, b, a);
        out.append("claims: in A's land, B may open chests: ").append(bUses).append(" (A: ").append(aUses)
                .append("); B may hurt A's cow: ").append(bHurtsCow).append(" (A: ").append(aHurtsCow)
                .append("); B may hurt A: ").append(bHurtsA).append("; A may hurt trespasser B: ").append(aHurtsB).append('\n');
        if (bUses || !aUses || bHurtsCow || !aHurtsCow || bHurtsA || !aHurtsB) ok = false;
        boolean treeInside = io.github.alexlacy.dominion.Territory.treeCrossesBorder(level, inA);
        out.append("claims: a tree at the centre of A's land crosses a border: ").append(treeInside).append('\n');
        if (treeInside) ok = false;

        var loc = io.github.alexlacy.dominion.scarcity.GrowthRules.locator(level);
        var kit = io.github.alexlacy.dominion.claims.SettlerKit.forPlace(loc, home.x(), home.z());
        out.append("claims: settler's supplies in ").append(io.github.alexlacy.dominion.claims.Claims.shortName(home.biome())).append(": ")
                .append(io.github.alexlacy.dominion.claims.SettlerKit.describe(kit)).append('\n');
        out.append("claims: /claim scouting line there: ").append(io.github.alexlacy.dominion.scarcity.GrowthRules.describePlace(level, home.x(), home.z())).append('\n');
        if (kit.size() < 3) ok = false; // a crafting table, a claim table and bread
        // The start map: cells with veins are marked, but no cell names an ore.
        var startMap = io.github.alexlacy.dominion.claims.ClaimTable.startView(b, io.github.alexlacy.dominion.claims.Claims.cellAt(BlockPos.containing(home.x(), 64, home.z())),
                io.github.alexlacy.dominion.claims.Claims.cellAt(BlockPos.containing(home.x(), 64, home.z())));
        long veinCells = startMap.cells().stream().filter(io.github.alexlacy.dominion.claims.ClaimMapPayload.Cell::vein).count();
        boolean leaks = startMap.cells().stream().anyMatch(c -> c.detail().contains("Ore veins"));
        out.append("claims: start map ").append(startMap.cells().size()).append(" cells, ").append(veinCells).append(" with a vein, names an ore: ").append(leaks).append('\n');
        if (!startMap.picker() || leaks || startMap.cells().isEmpty()) ok = false;

        // Wilderness: B can't break natural ground, can break what was placed, can't place a chest; placed blocks decay.
        BlockPos wild = null;
        for (var r : spots) {
            BlockPos p = new BlockPos((int) r.x() + 8, 0, (int) r.z() + 8);
            if (!io.github.alexlacy.dominion.Territory.isClaimed(p)) {
                int y = level.getChunk(p.getX() >> 4, p.getZ() >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, p.getX() & 15, p.getZ() & 15);
                wild = new BlockPos(p.getX(), y, p.getZ());
                break;
            }
        }
        if (wild == null) {
            out.append("claims: no wilderness spot found\n");
            return false;
        }
        var wilderness = io.github.alexlacy.dominion.claims.Wilderness.of(level);
        boolean breakNatural = io.github.alexlacy.dominion.Territory.canBreak(level, wild, b);
        BlockPos camp = wild.above();
        level.setBlock(camp, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 3);
        wilderness.placed(camp, level.getGameTime());
        boolean breakPlaced = io.github.alexlacy.dominion.Territory.canBreak(level, camp, b);
        BlockPos chest = camp.above();
        level.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
        boolean chestOk = io.github.alexlacy.dominion.Territory.canPlace(level, chest, b);
        level.removeBlock(chest, false);
        int gone = wilderness.decay(level, level.getGameTime() + io.github.alexlacy.dominion.DominionConfig.WILDERNESS_DECAY_MAX.getAsInt() * 60L * 20L + 1);
        boolean campGone = level.getBlockState(camp).isAir();
        out.append("claims: wilderness at ").append(wild.toShortString()).append(": break natural ground ").append(breakNatural)
                .append(", break a placed block ").append(breakPlaced).append(", place a chest ").append(chestOk)
                .append(", placed blocks decayed ").append(gone).append(campGone ? " (gone)" : " (STILL THERE)").append('\n');
        if (breakNatural || !breakPlaced || chestOk || gone < 1 || !campGone) ok = false;
        if (!checkNewcomerAtSpawn(level, out)) ok = false;
        if (!checkOutpost(level, plan, a, out)) ok = false;
        if (!checkVictory(a, out)) ok = false;
        if (!checkNutrition(level, out)) ok = false;
        if (!checkDeed(a, b, out)) ok = false;
        if (!checkTreaty(level, a, b, out)) ok = false;
        if (!checkCreativeTab(out)) ok = false;
        if (!checkTradingPost(level, a, b, out)) ok = false;
        if (!checkSiege(level, a, b, out)) ok = false;
        if (!checkStonesAndVillagers(level, a, out)) ok = false;

        // Saved form round-trips.
        var state = session.state();
        java.util.List<String> lines = new java.util.ArrayList<>(java.util.List.of(state.format().split("\n")));
        java.util.List<String> again = new java.util.ArrayList<>(java.util.List.of(io.github.alexlacy.dominion.claims.ClaimState.parse(state.format()).format().split("\n")));
        java.util.Collections.sort(lines);
        java.util.Collections.sort(again);
        out.append("claims: saved state has ").append(lines.size()).append(" lines, round trip ").append(lines.equals(again) ? "ok" : "DIFFERS").append('\n');
        if (!lines.equals(again)) ok = false;
        return ok;
    }

    /** The founding and paid claims above must be in claims.csv. */
    /**
     * The claim table around A's home: the map shows A's cells and open cells with prices, survives the network
     * codec, pays for an open cell from the table, and refuses to pay from far away.
     */
    private static boolean checkClaimTable(ServerLevel level, net.minecraft.server.level.ServerPlayer a, BlockPos homePos,
                                           io.github.alexlacy.dominion.core.CellPos centre, StringBuilder out) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, homePos.getX(), homePos.getZ());
        BlockPos table = new BlockPos(homePos.getX(), y, homePos.getZ());
        level.setBlockAndUpdate(table, io.github.alexlacy.dominion.claims.ClaimEvents.CLAIM_TABLE.get().defaultBlockState());
        a.setPos(table.getX() + 2.5, y, table.getZ() + 0.5);
        io.github.alexlacy.dominion.claims.ClaimTable.open(a, table);
        var view = io.github.alexlacy.dominion.claims.ClaimTable.view(a, centre, table, centre, "");
        int[] kinds = new int[6];
        int openIdx = -1;
        for (int i = 0; i < view.cells().size(); i++) {
            var cell = view.cells().get(i);
            kinds[cell.kind()]++;
            if (cell.kind() == io.github.alexlacy.dominion.claims.ClaimMapPayload.OPEN && openIdx < 0) openIdx = i;
        }
        int mine = io.github.alexlacy.dominion.claims.Claims.session().state().map().cellsOf(a.getUUID()).size();
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        io.github.alexlacy.dominion.claims.ClaimMapPayload.CODEC.encode(buf, view);
        boolean same = io.github.alexlacy.dominion.claims.ClaimMapPayload.CODEC.decode(buf).equals(view);
        int bytes = buf.writerIndex();
        boolean ok = view.cells().size() == 225 && kinds[0] == mine && kinds[1] >= 2 && view.canPay() && same;
        String detail = openIdx >= 0 ? view.cells().get(openIdx).detail().replace('\n', ' ') : "none";
        out.append(String.format("claim table: map %d cells (%d bytes, codec %s): %d yours, %d open, %d wild, %d taken, %d stronghold, %d sea; first open: %s%n",
                view.cells().size(), bytes, same ? "ok" : "MISMATCH", kinds[0], kinds[1], kinds[2], kinds[3], kinds[4], kinds[5], detail));
        if (openIdx < 0) return false;

        // Pay for that open cell from the table (A stands two blocks from it, not in the cell).
        var cell = new io.github.alexlacy.dominion.core.CellPos(view.centreX() - view.radius() + openIdx % view.side(),
                view.centreZ() - view.radius() + openIdx / view.side());
        var q = io.github.alexlacy.dominion.claims.Claims.quote(a, cell);
        // Half of each line in A's pack, the rest in a barrel beside the table: the table takes from both.
        BlockPos barrelPos = table.west();
        level.setBlockAndUpdate(barrelPos, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
        var barrel = (net.minecraft.world.Container) level.getBlockEntity(barrelPos);
        int slotIdx = 0;
        for (var slot : q.slots()) {
            var item = io.github.alexlacy.dominion.claims.Claims.item(slot.item());
            int max = new net.minecraft.world.item.ItemStack(item).getMaxStackSize();
            int inPack = slot.qty() / 2;
            for (int left = inPack; left > 0; left -= max) a.getInventory().add(new net.minecraft.world.item.ItemStack(item, Math.min(max, left)));
            for (int left = slot.qty() - inPack; left > 0 && slotIdx < barrel.getContainerSize(); left -= max) barrel.setItem(slotIdx++, new net.minecraft.world.item.ItemStack(item, Math.min(max, left)));
        }
        int storageSeen = io.github.alexlacy.dominion.claims.ClaimTable.storage(a, table).size();
        String paid = io.github.alexlacy.dominion.claims.ClaimTable.pay(a, cell);
        boolean barrelEmptied = barrel.isEmpty();
        level.removeBlock(barrelPos, false);
        // The deed for the cell waits in the table's tray, not in A's pack.
        var tableBe = level.getBlockEntity(table) instanceof io.github.alexlacy.dominion.claims.ClaimTableBlockEntity be ? be : null;
        var trayDeed = tableBe == null ? net.minecraft.world.item.ItemStack.EMPTY : tableBe.tray().getItem(0);
        boolean deedInTray = trayDeed.is(io.github.alexlacy.dominion.claims.ClaimEvents.DEED.get())
                && cell.equals(io.github.alexlacy.dominion.claims.DeedItem.cell(trayDeed));
        out.append("claim table: deed in the tray ").append(deedInTray).append('\n');
        if (!deedInTray) ok = false;
        if (tableBe != null) tableBe.tray().clearContent();
        int after = io.github.alexlacy.dominion.claims.Claims.session().state().map().cellsOf(a.getUUID()).size();
        // Walk 40 blocks away and try another open cell: refused.
        var view2 = io.github.alexlacy.dominion.claims.ClaimTable.view(a, centre, table, centre, "");
        io.github.alexlacy.dominion.core.CellPos other = null;
        for (int i = 0; i < view2.cells().size() && other == null; i++) {
            if (view2.cells().get(i).kind() == io.github.alexlacy.dominion.claims.ClaimMapPayload.OPEN) {
                other = new io.github.alexlacy.dominion.core.CellPos(view2.centreX() - view2.radius() + i % view2.side(),
                        view2.centreZ() - view2.radius() + i / view2.side());
            }
        }
        a.setPos(table.getX() + 0.5, y, table.getZ() + 40.5);
        if (other != null && other.equals(io.github.alexlacy.dominion.claims.Claims.cellAt(a.blockPosition()))) a.setPos(table.getX() + 40.5, y, table.getZ() + 0.5);
        String far = other == null ? "no other open cell" : io.github.alexlacy.dominion.claims.ClaimTable.pay(a, other);
        boolean atFar = io.github.alexlacy.dominion.claims.ClaimTable.atTable(a, table);
        out.append("claim table: pay from the table (half in the pack, half in ").append(storageSeen).append(" container beside it, emptied ").append(barrelEmptied).append("): ")
                .append(paid == null ? "paid, " + after + " cells" : paid)
                .append("; from 40 blocks away: ").append(far == null ? "PAID" : far).append('\n');
        if (paid != null || after != mine + 1 || far == null || atFar || other == null || storageSeen != 1 || !barrelEmptied) ok = false;
        level.removeBlock(table, false);
        return ok;
    }

    /** Every registered dominion: item is in the Dominion creative tab, and every token mob has a spawn egg. */
    private static boolean checkCreativeTab(StringBuilder out) {
        java.util.Set<net.minecraft.world.item.Item> tab = new java.util.HashSet<>(io.github.alexlacy.dominion.DominionTab.items());
        java.util.List<String> missing = new java.util.ArrayList<>();
        int total = 0;
        for (var e : net.minecraft.core.registries.BuiltInRegistries.ITEM.entrySet()) {
            if (!e.getKey().identifier().getNamespace().equals(io.github.alexlacy.dominion.Dominion.MODID)) continue;
            total++;
            if (!tab.contains(e.getValue())) missing.add(e.getKey().identifier().toString());
        }
        int eggs = io.github.alexlacy.dominion.mobs.TokenMobRegistry.EGG_ITEMS.size();
        int tokens = io.github.alexlacy.dominion.mobs.TokenMobRegistry.TYPES.size();
        boolean ok = missing.isEmpty() && eggs == tokens && total == tab.size();
        out.append("creative tab: ").append(tab.size()).append(" items, ").append(total).append(" registered, ")
                .append(eggs).append(" spawn eggs for ").append(tokens).append(" token mobs")
                .append(missing.isEmpty() ? "" : ", NOT IN TAB: " + missing).append(ok ? " ok" : " FAIL").append('\n');
        return ok;
    }


    /**
     * Trading post on A's border: placement rules, side-only slots, accepts cleared by any change and refused
     * while an offer is fresh, the swap, the visitor lock, and the visitor's goods going back to them (as a
     * parcel, since the test players aren't online) when the post comes down.
     */
    private static boolean checkTradingPost(ServerLevel level, net.minecraft.server.level.ServerPlayer a, net.minecraft.server.level.ServerPlayer b, StringBuilder out) {
        var s = io.github.alexlacy.dominion.claims.Claims.session();
        var map = s.state().map();
        int cb = s.layout().cellBlocks();
        io.github.alexlacy.dominion.core.CellPos edge = null;
        for (var c : map.cellsOf(a.getUUID())) {
            if (!a.getUUID().equals(map.owner(new io.github.alexlacy.dominion.core.CellPos(c.x() + 1, c.z())).orElse(null))) {
                edge = c;
                break;
            }
        }
        if (edge == null) {
            out.append("trading post: no border cell FAIL\n");
            return false;
        }
        int x = (edge.x() + 1) * cb - 1, z = edge.z() * cb + cb / 2;
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
        BlockPos at = new BlockPos(x, y, z);
        BlockPos inner = new BlockPos(edge.x() * cb + cb / 2, y, z);
        String onBorder = io.github.alexlacy.dominion.claims.TradingPostBlock.whyNot(a, at);
        String inside = io.github.alexlacy.dominion.claims.TradingPostBlock.whyNot(a, inner);
        boolean placeOk = onBorder == null
                && (inside != null) == io.github.alexlacy.dominion.DominionConfig.TRADING_POST_ON_BORDER.getAsBoolean();
        level.setBlockAndUpdate(at, io.github.alexlacy.dominion.claims.ClaimEvents.TRADING_POST.get().defaultBlockState());
        if (!(level.getBlockEntity(at) instanceof io.github.alexlacy.dominion.claims.TradingPostBlockEntity post)) {
            out.append("trading post: no block entity FAIL\n");
            return false;
        }
        boolean visitorMayOpen = io.github.alexlacy.dominion.Territory.canUse(level, at, b);
        String joinA = post.join(a, true), joinB = post.join(b, false);
        var c = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("dominion-smoke-trader-c".getBytes()), "smoke_c"));
        String joinC = post.join(c, false);
        var ma = new io.github.alexlacy.dominion.claims.TradingPostMenu(901, a.getInventory(), post, true, "smoke_a", "smoke_b");
        var mb = new io.github.alexlacy.dominion.claims.TradingPostMenu(902, b.getInventory(), post, false, "smoke_a", "smoke_b");
        int SIDE = io.github.alexlacy.dominion.claims.TradingPostBlockEntity.SIDE;
        var diamond = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 3);
        boolean slotsOk = ma.slots.get(0).mayPlace(diamond) && !ma.slots.get(SIDE).mayPlace(diamond)
                && mb.slots.get(SIDE).mayPlace(diamond) && !mb.slots.get(0).mayPlace(diamond)
                && !mb.slots.get(0).mayPickup(b) && !ma.slots.get(SIDE).mayPickup(a);
        post.ownerSide().setItem(0, diamond.copy());
        post.visitorSide().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 5));
        String fresh = post.accept(a, true);
        post.settle();
        String first = post.accept(a, true);
        boolean aHeld = post.ownerAccepts();
        post.visitorSide().setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 1));
        boolean cleared = !post.ownerAccepts() && !post.visitorAccepts();
        post.settle();
        post.accept(a, true);
        post.accept(b, false);
        boolean swapped = post.ownerSide().getItem(0).is(net.minecraft.world.item.Items.EMERALD) && post.ownerSide().getItem(1).is(net.minecraft.world.item.Items.DIRT)
                && post.visitorSide().getItem(0).is(net.minecraft.world.item.Items.DIAMOND) && post.visitorSide().getItem(0).getCount() == 3
                && !post.ownerAccepts() && !post.visitorAccepts();
        boolean logged = !io.github.alexlacy.dominion.claims.TradeLog.recent(level.getServer()).isEmpty();
        boolean openWhile = post.open();
        ma.removed(a);
        mb.removed(b);
        boolean closed = !post.open();
        // B left the diamonds on the visitor side: the post stays B's to collect from, C still can't use it.
        String joinC2 = post.join(c, false);
        // Take it down while B's diamonds are still there: they go to B (by parcel, since B isn't online).
        post.ownerSide().clearContent();
        level.removeBlock(at, false);
        int waiting = io.github.alexlacy.dominion.claims.Parcels.waiting(level.getServer(), b.getUUID());
        int before = io.github.alexlacy.dominion.claims.Claims.count(b.getInventory(), net.minecraft.world.item.Items.DIAMOND);
        io.github.alexlacy.dominion.claims.Parcels.onLogin(b);
        int got = io.github.alexlacy.dominion.claims.Claims.count(b.getInventory(), net.minecraft.world.item.Items.DIAMOND) - before;
        int after = io.github.alexlacy.dominion.claims.Parcels.waiting(level.getServer(), b.getUUID());
        // The parcel store survives saving (items need the registries to encode).
        var data = new io.github.alexlacy.dominion.claims.Parcels.Data();
        var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        boolean codecOk = io.github.alexlacy.dominion.claims.Parcels.Data.CODEC.encodeStart(ops, data).result().isPresent();
        b.getInventory().clearContent();
        boolean ok = placeOk && visitorMayOpen && joinA == null && joinB == null && joinC != null && slotsOk && fresh != null && first == null && aHeld
                && cleared && swapped && openWhile && closed && joinC2 != null && waiting == 1 && got == 3 && after == 0 && codecOk && logged;
        out.append("trading post: market board ").append(logged ? io.github.alexlacy.dominion.claims.TradeLog.recent(level.getServer()).get(0) : "EMPTY").append("; border ").append(onBorder == null ? "ok" : onBorder).append(", inside refused ").append(inside != null)
                .append(", visitor may open ").append(visitorMayOpen).append(", third trader refused ").append(joinC != null)
                .append(", side-only slots ").append(slotsOk).append(", fresh accept refused ").append(fresh != null)
                .append(", change clears accepts ").append(cleared).append(", swapped ").append(swapped)
                .append(", open/closed ").append(openWhile).append('/').append(closed).append(", locked to B ").append(joinC2 != null)
                .append(", parcel ").append(waiting).append(" waiting, ").append(got).append(" diamonds back, codec ").append(codecOk)
                .append(ok ? " ok" : " FAIL").append('\n');
        return ok;
    }


    /**
     * Siege camp: B pitches one in the wilderness beside one of A's bought cells; a second camp, one inside land
     * and one by A are refused; fed, it takes the cell after siegeHours (B gets the new deed); then B is on
     * cooldown. A starving camp collapses, and a broken one ends the siege.
     */
    private static boolean checkSiege(ServerLevel level, net.minecraft.server.level.ServerPlayer a, net.minecraft.server.level.ServerPlayer b, StringBuilder out) {
        var s = io.github.alexlacy.dominion.claims.Claims.session();
        var st = s.state();
        var map = st.map();
        int cb = s.layout().cellBlocks();
        var server = level.getServer();
        io.github.alexlacy.dominion.siege.Sieges.clearCooldowns(server, a.getUUID(), b.getUUID());
        io.github.alexlacy.dominion.claims.Treaties.endBetween(a.getUUID(), b.getUUID()); // the treaty test's, if any is left
        io.github.alexlacy.dominion.core.CellPos target = null;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int[] dir = null;
        for (var c : map.cellsOf(a.getUUID())) {
            if (st.anchorOf(c) != null || st.deedSerial(c) == 0) continue;
            for (int[] d : dirs) {
                if (map.owner(new io.github.alexlacy.dominion.core.CellPos(c.x() + d[0], c.z() + d[1])).isEmpty()) {
                    target = c;
                    dir = d;
                    break;
                }
            }
            if (target != null) break;
        }
        if (target == null) {
            out.append("siege: A has no bought cell beside the wilderness FAIL\n");
            return false;
        }
        // Two blocks outside the target cell's edge, in the wilderness.
        int cx = target.x() * cb + cb / 2, cz = target.z() * cb + cb / 2;
        int x = dir[0] == 1 ? (target.x() + 1) * cb + 1 : dir[0] == -1 ? target.x() * cb - 2 : cx;
        int z = dir[1] == 1 ? (target.z() + 1) * cb + 1 : dir[1] == -1 ? target.z() * cb - 2 : cz;
        level.getChunk(x >> 4, z >> 4);
        BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        BlockPos inLand = new BlockPos(cx, at.getY(), cz);
        String inside = io.github.alexlacy.dominion.siege.Sieges.whyNot(b, inLand);
        String byOwner = io.github.alexlacy.dominion.siege.Sieges.whyNot(a, at);
        String okHere = io.github.alexlacy.dominion.siege.Sieges.whyNot(b, at);
        // From B's own land bordering A's cell: allowed too; a defender can still open and break it there.
        var atCell = io.github.alexlacy.dominion.claims.Claims.cellAt(at);
        map.forceClaim(b.getUUID(), atCell);
        String ownLand = io.github.alexlacy.dominion.siege.Sieges.whyNot(b, at);
        map.release(atCell);
        var camp = (java.util.function.Supplier<io.github.alexlacy.dominion.siege.SiegeCampBlockEntity>) () -> {
            level.setBlockAndUpdate(at, io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP.get().defaultBlockState());
            var be = (io.github.alexlacy.dominion.siege.SiegeCampBlockEntity) level.getBlockEntity(at);
            io.github.alexlacy.dominion.siege.SiegeCampBlock.start(b, be);
            be.forceOnline = true;
            return be;
        };
        var c1 = camp.get();
        // Pitched in B's own land, the camp's cell is open to its defender: A may break the block under it.
        boolean wildFirst = !io.github.alexlacy.dominion.Territory.canBreak(level, at.below(), a);
        map.forceClaim(b.getUUID(), atCell);
        boolean defenderBreaks = io.github.alexlacy.dominion.Territory.canBreak(level, at.below(), a);
        map.release(atCell);
        boolean raidable = io.github.alexlacy.dominion.Territory.needed(level, at) == io.github.alexlacy.dominion.core.Treaty.Tier.NONE;
        String second = io.github.alexlacy.dominion.siege.Sieges.whyNot(b, at.offset(dir[1], 0, dir[0]));
        int perHour = io.github.alexlacy.dominion.DominionConfig.SIEGE_FOOD_PER_HOUR.getAsInt();
        int hours = io.github.alexlacy.dominion.DominionConfig.SIEGE_HOURS.getAsInt();
        c1.supplies().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, Math.min(64, perHour * hours)));
        c1.supplies().setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, Math.max(0, Math.min(64, perHour * hours - 64))));
        c1.advance(level, (long) hours * 1800);
        boolean halfway = c1.progress() == (long) hours * 1800 && a.getUUID().equals(io.github.alexlacy.dominion.claims.Claims.owner(target));
        c1.advance(level, (long) hours * 3600);
        boolean taken = b.getUUID().equals(io.github.alexlacy.dominion.claims.Claims.owner(target));
        boolean campGone = !level.getBlockState(at).is(io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP.get());
        int deedOwed = io.github.alexlacy.dominion.claims.Parcels.waiting(server, b.getUUID());
        String cooldown = io.github.alexlacy.dominion.siege.Sieges.whyNot(b, at);
        // Give the cell back to A (with a fresh deed) and try a camp with no food, then one that's broken.
        map.forceClaim(a.getUUID(), target);
        io.github.alexlacy.dominion.claims.Deeds.mint(target);
        io.github.alexlacy.dominion.siege.Sieges.clearCooldowns(server, a.getUUID(), b.getUUID());
        var c2 = camp.get();
        // A new camp is provisioned for its first minutes; run past them so it must eat from its empty supplies.
        c2.advance(level, io.github.alexlacy.dominion.DominionConfig.SIEGE_START_MINUTES.getAsInt() * 60L + 1);
        boolean starved = !level.getBlockState(at).is(io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP.get())
                && io.github.alexlacy.dominion.siege.Sieges.campOf(server, b.getUUID()) == null
                && a.getUUID().equals(io.github.alexlacy.dominion.claims.Claims.owner(target));
        io.github.alexlacy.dominion.siege.Sieges.clearCooldowns(server, a.getUUID(), b.getUUID());
        camp.get();
        boolean running = io.github.alexlacy.dominion.siege.Sieges.campOf(server, b.getUUID()) != null;
        level.removeBlock(at, false);
        boolean brokenEnds = running && io.github.alexlacy.dominion.siege.Sieges.campOf(server, b.getUUID()) == null;
        io.github.alexlacy.dominion.siege.Sieges.clearCooldowns(server, a.getUUID(), b.getUUID());
        io.github.alexlacy.dominion.claims.Parcels.onLogin(b);
        b.getInventory().clearContent();
        st.setDirty();
        boolean ok = inside != null && byOwner != null && okHere == null && ownLand == null && wildFirst && defenderBreaks && raidable && second != null && halfway && taken && campGone && deedOwed == 1
                && cooldown != null && starved && brokenEnds;
        out.append("siege: in land refused ").append(inside != null).append(", by the owner refused ").append(byOwner != null)
                .append(", beside A's cell ").append(okHere == null ? "ok" : okHere).append(", from B's own land ").append(ownLand == null ? "ok" : ownLand).append(", defender may break in B's camp cell ").append(wildFirst && defenderBreaks).append(", anyone may open it ").append(raidable).append(", second camp refused ").append(second != null)
                .append(", halfway still A's ").append(halfway).append(", after ").append(hours).append("h taken ").append(taken)
                .append(" (camp gone ").append(campGone).append(", deed owed ").append(deedOwed).append("), then cooldown ").append(cooldown != null)
                .append(", no food collapses ").append(starved).append(", broken ends it ").append(brokenEnds).append(ok ? " ok" : " FAIL").append('\n');
        return ok;
    }


    /** A dropped Founding Stone can't be hurt or despawn; a villager in A's land takes a little off A's prices. */
    private static boolean checkStonesAndVillagers(ServerLevel level, net.minecraft.server.level.ServerPlayer a, StringBuilder out) {
        var stone = new net.minecraft.world.entity.item.ItemEntity(level, a.getX(), a.getY() + 1, a.getZ(),
                new net.minecraft.world.item.ItemStack(io.github.alexlacy.dominion.claims.ClaimEvents.FOUNDING_STONE.get()));
        level.addFreshEntity(stone);
        boolean safe = !stone.hurtServer(level, level.damageSources().lava(), 100f) && stone.isAlive();
        stone.setItem(net.minecraft.world.item.ItemStack.EMPTY);
        stone.discard();
        var s = io.github.alexlacy.dominion.claims.Claims.session();
        int cb = s.layout().cellBlocks();
        var cell = s.state().map().cellsOf(a.getUUID()).iterator().next();
        int x = cell.x() * cb + cb / 2, z = cell.z() * cb + cb / 2;
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        double before = io.github.alexlacy.dominion.claims.Villagers.factor(a.getUUID(), new io.github.alexlacy.dominion.core.CellPos(cell.x() + 1, cell.z()));
        var v = net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boolean spawned = v != null;
        double after = before;
        if (v != null) {
            v.setPos(x + 0.5, y, z + 0.5);
            io.github.alexlacy.dominion.claims.Villagers.scan(level, java.util.List.of(v));
            after = io.github.alexlacy.dominion.claims.Villagers.factor(a.getUUID(), new io.github.alexlacy.dominion.core.CellPos(cell.x() + 1, cell.z()));
            io.github.alexlacy.dominion.claims.Villagers.clear();
        }
        // Offline decay: off, nothing goes; on, a player 8 days away loses one cell (bought first), then not again the same day.
        var st = s.state();
        var server = level.getServer();
        long now = System.currentTimeMillis();
        var snapshot = new java.util.HashMap<>(st.map().all());
        for (java.util.UUID u : new java.util.HashSet<>(snapshot.values())) st.seen(u, now - 8 * 86_400_000L);
        int whenOff = io.github.alexlacy.dominion.claims.Deeds.offlineDecay(server, now);
        io.github.alexlacy.dominion.DominionConfig.OFFLINE_DECAY.set(true);
        int owners = new java.util.HashSet<>(snapshot.values()).size();
        int whenOn = io.github.alexlacy.dominion.claims.Deeds.offlineDecay(server, now);
        int again = io.github.alexlacy.dominion.claims.Deeds.offlineDecay(server, now + 3_600_000L);
        io.github.alexlacy.dominion.DominionConfig.OFFLINE_DECAY.set(false);
        snapshot.forEach((c, u) -> st.map().forceClaim(u, c));
        for (java.util.UUID u : new java.util.HashSet<>(snapshot.values())) st.seen(u, now);
        st.setDirty();
        boolean decayOk = whenOff == 0 && whenOn == owners && again == 0;
        out.append("offline decay: off ").append(whenOff).append(" cells, on ").append(whenOn).append(" (one each for ").append(owners)
                .append(" owners), an hour later ").append(again).append(decayOk ? " ok" : " FAIL").append('\n');
        boolean ok = safe && spawned && after < before && decayOk;
        out.append("stones: dropped Founding Stone damage-proof ").append(safe).append("; villagers: A's price factor ")
                .append(String.format("%.2f -> %.2f", before, after)).append(" with a villager").append(ok ? " ok" : " FAIL").append('\n');
        return ok;
    }

    /**
     * Treaties at a treaty table in A's land: B can't touch A's land; signing needs both at the table and paper;
     * a change to the draft takes signatures back; signed Passage lets B open A's wooden trapdoor but not a
     * chest, button or other container (a furnace here, standing in for modded ones such as Tin Golems' retrieval
     * block), Trust adds those, Alliance adds breaking; it's one-way (A gets nothing in B's land); each
     * gets a copy; destroying B's copy voids it.
     */
    private static boolean checkTreaty(ServerLevel level, net.minecraft.server.level.ServerPlayer a, net.minecraft.server.level.ServerPlayer b, StringBuilder out) {
        var s = io.github.alexlacy.dominion.claims.Claims.session();
        int cb = s.layout().cellBlocks();
        var cell = s.state().map().cellsOf(a.getUUID()).iterator().next();
        int x = cell.x() * cb + 3, z = cell.z() * cb + 3;
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 2;
        BlockPos trap = new BlockPos(x, y, z), chest = trap.east(), button = trap.east(2), dirt = trap.east(3), furnace = trap.east(4), tablePos = trap.east(5);
        level.setBlockAndUpdate(trap, net.minecraft.world.level.block.Blocks.OAK_TRAPDOOR.defaultBlockState());
        level.setBlockAndUpdate(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(button, net.minecraft.world.level.block.Blocks.STONE_BUTTON.defaultBlockState());
        level.setBlockAndUpdate(dirt, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(furnace, net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState());
        level.setBlockAndUpdate(tablePos, io.github.alexlacy.dominion.claims.ClaimEvents.TREATY_TABLE.get().defaultBlockState());
        var table = (io.github.alexlacy.dominion.claims.TreatyTableBlockEntity) level.getBlockEntity(tablePos);
        boolean guestMayOpen = io.github.alexlacy.dominion.Territory.canUse(level, tablePos, b);
        java.util.function.Supplier<String> probe = () -> (io.github.alexlacy.dominion.Territory.canUse(level, trap, b) ? "T" : "t")
                + (io.github.alexlacy.dominion.Territory.canUse(level, chest, b) ? "C" : "c")
                + (io.github.alexlacy.dominion.Territory.canUse(level, button, b) ? "B" : "b")
                + (io.github.alexlacy.dominion.Territory.canUse(level, furnace, b) ? "F" : "f")
                + (io.github.alexlacy.dominion.Territory.canBreak(level, dirt, b) ? "D" : "d");
        String none = probe.get();
        String joinA = table.join(a, true), joinB = table.join(b, false);
        var ma = new io.github.alexlacy.dominion.claims.TreatyTableMenu(911, a.getInventory(), table, true, "smoke_a");
        var mb = new io.github.alexlacy.dominion.claims.TreatyTableMenu(912, b.getInventory(), table, false, "smoke_a");
        boolean guestCantPaper = !mb.slots.get(0).mayPlace(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER));
        table.settle();
        String noPaper = table.sign(a, true);
        java.util.List<String> problems = new java.util.ArrayList<>();
        int[] copiesA = {0}, copiesB = {0};
        java.util.function.Function<io.github.alexlacy.dominion.core.Treaty.Tier, String> treaty = tier -> {
            table.paperSlot().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER, 2));
            ma.draft(a, tier.ordinal(), "Smoke terms for " + tier.id);
            String fresh = table.sign(a, true);
            table.settle();
            table.sign(a, true);
            // B (the guest) can't change the draft; a change by the host takes A's signature back.
            mb.draft(b, io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE.ordinal(), "B's terms");
            boolean guestNoEdit = table.terms().equals("Smoke terms for " + tier.id);
            ma.draft(a, tier.ordinal(), "Smoke terms for " + tier.id + ", amended");
            boolean cleared = !table.hostSigned();
            table.settle();
            table.sign(a, true);
            table.sign(b, false);
            if (fresh == null) problems.add(tier.id + ": signed straight after a change");
            if (!guestNoEdit) problems.add(tier.id + ": guest edited the draft");
            if (!cleared) problems.add(tier.id + ": change didn't clear the signature");
            if (table.paperSlot().getItem(0).getCount() != 1) problems.add(tier.id + ": paper not used once");
            copiesA[0] = io.github.alexlacy.dominion.claims.Claims.count(a.getInventory(), io.github.alexlacy.dominion.claims.ClaimEvents.TREATY.get());
            copiesB[0] = io.github.alexlacy.dominion.claims.Claims.count(b.getInventory(), io.github.alexlacy.dominion.claims.ClaimEvents.TREATY.get());
            return probe.get();
        };
        String passage = treaty.apply(io.github.alexlacy.dominion.core.Treaty.Tier.PASSAGE);
        String trust = treaty.apply(io.github.alexlacy.dominion.core.Treaty.Tier.TRUST);
        String alliance = treaty.apply(io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE);
        boolean oneWay = io.github.alexlacy.dominion.claims.Treaties.tier(b.getUUID(), a.getUUID()) == io.github.alexlacy.dominion.core.Treaty.Tier.NONE;
        // B's newest copy, burnt: the treaty is void. Older copies (superseded) were already void.
        net.minecraft.world.item.ItemStack bCopy = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < b.getInventory().getContainerSize(); i++) {
            var st = b.getInventory().getItem(i);
            if (st.is(io.github.alexlacy.dominion.claims.ClaimEvents.TREATY.get()) && io.github.alexlacy.dominion.claims.Treaties.live(st)) bCopy = st;
        }
        int live = bCopy.isEmpty() ? 0 : 1;
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, a.getX(), a.getY() + 1, a.getZ(), bCopy.copy());
        level.addFreshEntity(drop);
        drop.discard();
        String burnt = probe.get();
        ma.removed(a);
        mb.removed(b);
        boolean closed = !table.open();
        b.getInventory().clearContent();
        a.getInventory().clearContent();
        for (BlockPos p : java.util.List.of(trap, chest, button, dirt, furnace, tablePos)) level.removeBlock(p, false);
        boolean ok = guestMayOpen && joinA == null && joinB == null && guestCantPaper && noPaper != null && problems.isEmpty()
                && none.equals("tcbfd") && passage.equals("Tcbfd") && trust.equals("TCBFd") && alliance.equals("TCBFD") && oneWay
                && copiesA[0] == 3 && copiesB[0] == 3 && live == 1 && burnt.equals("tcbfd") && closed;
        out.append("treaty table (door/chest/button/furnace/break for B in A's land): none ").append(none).append(", passage ").append(passage)
                .append(", trust ").append(trust).append(", alliance ").append(alliance).append(", one-way ").append(oneWay)
                .append(", copies ").append(copiesA[0]).append('/').append(copiesB[0]).append(", B's copy burnt: ").append(burnt).append(" (live copy found ").append(live).append(")")
                .append(", guest may open ").append(guestMayOpen).append(", no paper: ").append(noPaper)
                .append(problems.isEmpty() ? "" : ", problems " + problems).append(ok ? " ok" : " FAIL").append('\n');
        return ok;
    }

    /**
     * Deeds: a bought cell's deed changes hands by use: B right-clicks it and owns the cell, A takes it back the
     * same way. Destroyed as a dropped item (despawn, lava), the cell goes back to the wild and the deed is void.
     * Founding cells have no deed. Carried deeds drop on death even with keepInventory.
     */
    private static boolean checkDeed(net.minecraft.server.level.ServerPlayer a, net.minecraft.server.level.ServerPlayer b, StringBuilder out) {
        var s = io.github.alexlacy.dominion.claims.Claims.session();
        var map = s.state().map();
        io.github.alexlacy.dominion.core.CellPos bought = null;
        for (var c : map.cellsOf(a.getUUID())) if (s.state().anchorOf(c) == null) { bought = c; break; }
        if (bought == null) {
            out.append("deed: A has no bought cell\n");
            return false;
        }
        boolean foundingUndeeded = map.cellsOf(a.getUUID()).stream().filter(c -> s.state().anchorOf(c) != null).allMatch(c -> s.state().deedSerial(c) == 0);
        var deed = io.github.alexlacy.dominion.claims.Deeds.mint(bought);
        String own = io.github.alexlacy.dominion.claims.DeedItem.redeem(a, deed);
        String toB = io.github.alexlacy.dominion.claims.DeedItem.redeem(b, deed);
        boolean bHolds = b.getUUID().equals(map.owner(bought).orElse(null));
        String back = io.github.alexlacy.dominion.claims.DeedItem.redeem(a, deed);
        boolean aHolds = a.getUUID().equals(map.owner(bought).orElse(null));
        // Dropped and destroyed (as despawning or lava would): the cell is wilderness, the deed void.
        var level = (ServerLevel) a.level();
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, a.getX(), a.getY() + 1, a.getZ(), deed.copy());
        level.addFreshEntity(drop);
        drop.discard();
        boolean wild = map.owner(bought).isEmpty();
        String afterBurn = io.github.alexlacy.dominion.claims.DeedItem.redeem(b, deed);
        // A picked-up deed is not destroyed: an item entity emptied by a pickup leaves the cell alone.
        map.forceClaim(a.getUUID(), bought);
        var deed2 = io.github.alexlacy.dominion.claims.Deeds.mint(bought);
        var picked = new net.minecraft.world.entity.item.ItemEntity(level, a.getX(), a.getY() + 1, a.getZ(), deed2.copy());
        level.addFreshEntity(picked);
        picked.setItem(net.minecraft.world.item.ItemStack.EMPTY);
        picked.discard();
        boolean pickupSafe = a.getUUID().equals(map.owner(bought).orElse(null)) && io.github.alexlacy.dominion.claims.DeedItem.live(deed2);
        a.getInventory().add(deed2.copy());
        int dropped = io.github.alexlacy.dominion.claims.DeedItem.dropDeeds(a);
        s.state().setDirty();
        out.append("deed: founding cells have none ").append(foundingUndeeded).append(" | A uses own: ").append(own.startsWith("You already") ? "already A's" : own)
                .append(" | B uses it: ").append(bHolds ? "B owns it" : toB).append(" | A uses it back: ").append(aHolds ? "A owns it" : back)
                .append(" | destroyed: cell wild ").append(wild).append(", deed then: ").append(afterBurn.contains("void") ? "void" : afterBurn)
                .append(" | picked up, not destroyed ").append(pickupSafe).append(" | dropped on death ").append(dropped).append('\n');
        boolean ok = foundingUndeeded && own.startsWith("You already") && bHolds && aHolds && wild && afterBurn.contains("void") && pickupSafe && dropped == 1;
        if (!ok) out.append("deed: FAILED\n");
        return ok;
    }

    /**
     * Nutritional variety: every vanilla food has a group; a steak-only diet goes bland (less saturation, no
     * bonus), all six groups thrive (+6 max health), and a real use-item event for bread is counted.
     */
    private static boolean checkNutrition(ServerLevel level, StringBuilder out) {
        java.util.List<String> unknown = new java.util.ArrayList<>();
        int foods = 0;
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            var stack = new net.minecraft.world.item.ItemStack(item);
            if (stack.get(net.minecraft.core.component.DataComponents.FOOD) == null) continue;
            foods++;
            if (io.github.alexlacy.dominion.diet.FoodGroups.of(stack) == null) unknown.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString());
        }
        var c = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("dominion-smoke-diet".getBytes()), "smoke_diet"));
        io.github.alexlacy.dominion.diet.Nutrition.reset(c);
        var meat = java.util.Set.of(io.github.alexlacy.dominion.core.Diet.Group.MEAT);
        io.github.alexlacy.dominion.core.Diet.Tier t = null;
        for (int i = 0; i < 14; i++) t = io.github.alexlacy.dominion.diet.Nutrition.meal(c, meat, 8, 12.8f);
        c.getFoodData().setSaturation(5f);
        io.github.alexlacy.dominion.diet.Nutrition.meal(c, meat, 8, 4f);
        float blandSat = c.getFoodData().getSaturationLevel();
        float blandMax = c.getMaxHealth();
        var bland = t;
        for (int r = 0; r < 3; r++) for (var g : io.github.alexlacy.dominion.core.Diet.Group.values()) t = io.github.alexlacy.dominion.diet.Nutrition.meal(c, java.util.Set.of(g), 6, 6f);
        float thrivingMax = c.getMaxHealth();
        int mealsBefore = io.github.alexlacy.dominion.diet.Nutrition.state(c).meals();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish(
                c, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD), 0, net.minecraft.world.item.ItemStack.EMPTY));
        int mealsAfter = io.github.alexlacy.dominion.diet.Nutrition.state(c).meals();
        String text = io.github.alexlacy.dominion.diet.Nutrition.describe(c);
        io.github.alexlacy.dominion.diet.Nutrition.reset(c);
        float resetMax = c.getMaxHealth();
        out.append(String.format("nutrition: %d foods, unclassified %s | steak only: %s, saturation 5 -> %.1f after a 4-saturation steak, max health %.0f"
                        + " | all six: %s, max health %.0f | bread event counted: %s | after reset max health %.0f%n",
                foods, unknown, bland, blandSat, blandMax, t, thrivingMax, mealsAfter == mealsBefore + 1, resetMax));
        out.append(text).append('\n');
        boolean ok = unknown.isEmpty() && bland == io.github.alexlacy.dominion.core.Diet.Tier.BLAND && Math.abs(blandSat - 4f) < 0.01f && blandMax == 20f
                && t == io.github.alexlacy.dominion.core.Diet.Tier.THRIVING && thrivingMax == 26f && mealsAfter == mealsBefore + 1 && resetMax == 20f;
        if (!ok) out.append("nutrition: FAILED\n");
        return ok;
    }

    /** Victory points: A's score adds up, achievements are loaded as advancements, the sidebar is up. */
    private static boolean checkVictory(net.minecraft.server.level.ServerPlayer a, StringBuilder out) {
        io.github.alexlacy.dominion.score.VictoryPoints.update();
        var score = io.github.alexlacy.dominion.score.VictoryPoints.score(a.getUUID());
        String check = io.github.alexlacy.dominion.score.VictoryPoints.selfCheck();
        String text = io.github.alexlacy.dominion.score.VictoryPoints.describe(a);
        out.append("victory: A ").append(score).append(" = ").append(score.total()).append(" VP; ").append(check).append('\n');
        out.append(text).append('\n');
        boolean ok = check.startsWith("advancements 5/5 + root") && check.contains("sidebar true") && score.biomes() > 0
                && !check.contains("tokens 0") && text.contains("Victory points");
        if (!ok) out.append("victory: FAILED\n");
        return ok;
    }

    /**
     * An Outpost Stone, a second start: next to A's land it's refused (claim instead); far away it claims 1 cell,
     * and a second stone on the same spot is refused. Undone after.
     */
    private static boolean checkOutpost(ServerLevel level, ContinentPlan plan, net.minecraft.server.level.ServerPlayer a, StringBuilder out) {
        var s = io.github.alexlacy.dominion.claims.Claims.session();
        var map = s.state().map();
        int gap = s.layout().foundingGapCells(), cb = s.layout().cellBlocks();
        io.github.alexlacy.dominion.core.CellPos target = null;
        for (var r : plan.regions()) {
            var c = s.layout().grid().cellOfBlock((int) r.x(), (int) r.z());
            var info = s.survey().cell(c);
            if (info.claimable() && info.landShare() > 0.5 && map.checkOutpost(a.getUUID(), c, gap) == io.github.alexlacy.dominion.core.ClaimMap.Result.OK) {
                target = c;
                break;
            }
        }
        var mine = map.cellsOf(a.getUUID());
        var edge = mine.iterator().next();
        BlockPos nextTo = new BlockPos((edge.x() + 1) * cb + cb / 2 + cb, 70, edge.z() * cb + cb / 2);
        String near = io.github.alexlacy.dominion.claims.OutpostStoneItem.use(a, nextTo, net.minecraft.core.Direction.UP);
        if (target == null) {
            out.append("outpost: no spot far from everyone (fine in a crowded small world); next to A's land: ").append(near).append('\n');
            return !near.startsWith("Outpost founded");
        }
        BlockPos at = new BlockPos(target.x() * cb + cb / 2, 70, target.z() * cb + cb / 2);
        int before = map.cellsOf(a.getUUID()).size();
        // A real spot on the surface, so the stone can stand as the outpost's altar.
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        // Open ground near the cell's centre: not a tree trunk, with room above for the altar and two blocks east.
        BlockPos centreAt = at;
        for (int k = 0; k < 64; k++) {
            int ox = (k % 8 - 4) * 2, oz = (k / 8 - 4) * 2;
            int x = centreAt.getX() + ox, z = centreAt.getZ() + oz;
            BlockPos g = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
            var st = level.getBlockState(g);
            boolean open = !st.is(net.minecraft.tags.BlockTags.LOGS) && !st.is(net.minecraft.tags.BlockTags.LEAVES) && st.getFluidState().isEmpty()
                    && level.getBlockState(g.above()).canBeReplaced() && level.getBlockState(g.east(2).above()).canBeReplaced()
                    && level.getBlockState(g.east(2)).isSolid();
            at = g;
            if (open) break;
        }
        String founded = io.github.alexlacy.dominion.claims.OutpostStoneItem.use(a, at, net.minecraft.core.Direction.UP);
        // The altar is the outpost's deed: a second stone there just finds it standing; mined, it can be restored.
        BlockPos altarAt = level.getBlockState(at.above()).is(io.github.alexlacy.dominion.claims.ClaimEvents.OUTPOST_ALTAR.get()) ? at.above() : at;
        String again = io.github.alexlacy.dominion.claims.OutpostStoneItem.use(a, at.east(2), net.minecraft.core.Direction.UP);
        level.removeBlock(altarAt, false);
        io.github.alexlacy.dominion.claims.Deeds.checkAltars(level);
        var anchor = s.state().anchorOf(target);
        boolean lost = anchor != null && anchor.altar == null && anchor.lostSince > 0;
        String restored = io.github.alexlacy.dominion.claims.OutpostStoneItem.use(a, at.east(2), net.minecraft.core.Direction.UP);
        boolean back = anchor != null && anchor.altar != null;
        if (anchor != null && anchor.altar != null) level.removeBlock(anchor.altar, false);
        int after = map.cellsOf(a.getUUID()).size();
        boolean centreMine = a.getUUID().equals(io.github.alexlacy.dominion.claims.Claims.owner(target));
        out.append(String.format("outpost stone: next to A's land: %s | far away: %s | another stone while it stands: %s | cells %d -> %d | mined, grace clock started %b | restored: %s %b%n",
                near, founded, again, before, after, lost, restored, back));
        map.release(target);
        s.state().forgetCore(target);
        s.state().setDirty();
        return !near.startsWith("Outpost founded") && founded.startsWith("Outpost founded") && !again.startsWith("Outpost founded")
                && after == before + 1 && centreMine && lost && restored.startsWith("Outpost altar restored") && back;
    }

    /** The Founding Altar: set down in A's own land, refused outside it, and explosion-proof. */
    private static boolean checkAltar(ServerLevel level, net.minecraft.server.level.ServerPlayer a, BlockPos homePos, int cb, StringBuilder out) {
        var altar = io.github.alexlacy.dominion.claims.ClaimEvents.FOUNDING_ALTAR.get();
        // A clear spot in A's land (not under a tree).
        BlockPos ground = null;
        for (int d = 3; d < 40 && ground == null; d++) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, homePos.getX() + d, homePos.getZ() + 3);
            BlockPos g = new BlockPos(homePos.getX() + d, y - 1, homePos.getZ() + 3);
            if (level.getBlockState(g.above()).canBeReplaced() && !level.getBlockState(g).canBeReplaced()) ground = g;
        }
        if (ground == null) ground = new BlockPos(homePos.getX() + 3, level.getHeight(Heightmap.Types.MOTION_BLOCKING, homePos.getX() + 3, homePos.getZ() + 3) - 1, homePos.getZ() + 3);
        String home = io.github.alexlacy.dominion.claims.FoundingStoneItem.moveAltar(a, ground, net.minecraft.core.Direction.UP);
        BlockPos placed = level.getBlockState(ground).is(altar) ? ground : ground.above();
        boolean there = level.getBlockState(placed).is(altar);
        BlockPos away = homePos.offset(cb * 6, 0, 0);
        int ay = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, away.getX(), away.getZ());
        BlockPos awayGround = new BlockPos(away.getX(), ay - 1, away.getZ());
        boolean awayIsA = a.getUUID().equals(io.github.alexlacy.dominion.claims.Claims.owner(io.github.alexlacy.dominion.claims.Claims.cellAt(awayGround)));
        String outside = io.github.alexlacy.dominion.claims.FoundingStoneItem.moveAltar(a, awayGround, net.minecraft.core.Direction.UP);
        float resistance = altar.getExplosionResistance();
        out.append("altar: in A's land: ").append(home == null ? (there ? "placed" : "NOT PLACED") : home)
                .append("; 6 cells away: ").append(outside == null ? "PLACED" : "refused (" + outside + ")")
                .append("; explosion resistance ").append(resistance).append('\n');
        boolean ok = home == null && there && outside != null && !awayIsA && resistance >= 1200;
        level.removeBlock(placed, false);
        // Mined: the grace clock starts; past it, one cell a period falls away (bought cells first), then it's restored.
        var st = io.github.alexlacy.dominion.claims.Claims.session().state();
        io.github.alexlacy.dominion.claims.Deeds.checkAltars(level);
        var anchor = st.anchorOf(io.github.alexlacy.dominion.claims.Claims.cellAt(placed));
        boolean lost = anchor != null && anchor.altar == null && anchor.lostSince > 0;
        var beforeCells = st.map().cellsOf(a.getUUID());
        // Only A's altar is down for this test: the other test players founded without one.
        for (var other : st.anchors()) if (!other.owner.equals(a.getUUID())) other.lostSince = 0;
        long hour = 3_600_000L, now = System.currentTimeMillis();
        int early = io.github.alexlacy.dominion.claims.Deeds.decay(level.getServer(), now + hour);
        int late = io.github.alexlacy.dominion.claims.Deeds.decay(level.getServer(), now + (io.github.alexlacy.dominion.DominionConfig.ALTAR_GRACE_HOURS.getAsInt() + 1) * hour);
        int again = io.github.alexlacy.dominion.claims.Deeds.decay(level.getServer(), now + (io.github.alexlacy.dominion.DominionConfig.ALTAR_GRACE_HOURS.getAsInt() + 2) * hour);
        var gone = new java.util.HashSet<>(beforeCells);
        gone.removeAll(st.map().cellsOf(a.getUUID()));
        boolean boughtFirst = gone.size() == 1 && st.anchorOf(gone.iterator().next()) == null;
        for (var c : gone) st.map().forceClaim(a.getUUID(), c);
        if (anchor != null) st.anchor(anchor.centre, a.getUUID(), true, null, now);
        out.append("altar decay: mined, clock started ").append(lost).append("; after 1h ").append(early).append(" cells lost, past grace ").append(late)
                .append(", an hour later ").append(again).append(" (one per ").append(io.github.alexlacy.dominion.DominionConfig.ALTAR_DECAY_HOURS.getAsInt())
                .append("h); first to go was bought land ").append(boughtFirst).append('\n');
        ok &= lost && early == 0 && late == 1 && again == 0 && boughtFirst;
        return ok;
    }

    /**
     * A brand-new survival player who hasn't founded yet tries to mine natural ground around the world spawn the
     * way the game does it (ServerPlayerGameMode.destroyBlock, which fires the break event): nothing may break,
     * not even over a stronghold (unclaimed, it's ordinary wilderness).
     */
    private static boolean checkNewcomerAtSpawn(ServerLevel level, StringBuilder out) {
        var c = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("dominion-smoke-newcomer".getBytes()), "smoke_newcomer"));
        c.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        int tried = 0, broke = 0;
        StringBuilder where = new StringBuilder();
        // Out to 160 blocks: with the wider founding gap, test founders in a small world can cover most of spawn.
        for (int dx = -160; dx <= 160; dx += 16) {
            for (int dz = -160; dz <= 160; dz += 16) {
                level.getChunk(dx >> 4, dz >> 4); // generate it: an unloaded chunk reads as air
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, dx, dz) - 1;
                BlockPos pos = new BlockPos(dx, y, dz);
                var before = level.getBlockState(pos);
                if (before.isAir() || !before.getFluidState().isEmpty() || io.github.alexlacy.dominion.Territory.isClaimed(pos)) continue;
                tried++;
                c.setPos(dx + 0.5, y + 1, dz + 1.5);
                boolean destroyed = c.gameMode.destroyBlock(pos);
                if (destroyed || level.getBlockState(pos).isAir()) {
                    broke++;
                    where.append(' ').append(pos.toShortString()).append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(before.getBlock()));
                    level.setBlockAndUpdate(pos, before);
                }
            }
        }
        double nearest = Double.MAX_VALUE;
        for (var site : io.github.alexlacy.dominion.worldgen.StrongholdSites.sites(level)) nearest = Math.min(nearest, Math.hypot(site.x(), site.z()));
        out.append("newcomer at spawn (not founded, survival, real break path): broke ").append(broke).append(" of ").append(tried)
                .append(" natural blocks").append(broke > 0 ? ":" + where : "").append("; nearest stronghold ").append(Math.round(nearest)).append(" blocks from 0,0\n");
        return tried >= 5 && broke == 0;
    }

    /**
     * /dominion pregen: its area holds the centre, every planned region centre and stronghold, and is sized to
     * the land; start, status and stop answer and keep their place in the world's data folder.
     */
    private static boolean checkPregen(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        int[] area = Pregen.area();
        int n = area.length / 2;
        java.util.Set<Long> set = new java.util.HashSet<>();
        for (int k = 0; k < area.length; k += 2) set.add(chunkKey(area[k], area[k + 1]));
        int missing = 0;
        for (var r : plan.regions()) if (!set.contains(chunkKey(Math.floorDiv((int) r.x(), 16), Math.floorDiv((int) r.z(), 16)))) missing++;
        for (var st : io.github.alexlacy.dominion.worldgen.StrongholdSites.sites(level)) if (!set.contains(chunkKey(st.chunkX(), st.chunkZ()))) missing++;
        double land = Math.PI * plan.continentRadius() * plan.continentRadius() / 256;
        var server = level.getServer();
        String started = Pregen.start(server, null);
        boolean wasRunning = Pregen.running();
        String status = Pregen.status();
        String stopped = Pregen.stop(server);
        java.nio.file.Path file = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.DATA).resolve("dominion_pregen.txt");
        String saved;
        try {
            saved = java.nio.file.Files.readString(file).trim();
        } catch (java.io.IOException e) {
            saved = "unreadable: " + e.getMessage();
        }
        // The farthest chunks in the list are real, generatable chunks.
        int far = 0;
        for (int k = Math.max(0, area.length - 8); k < area.length; k += 2) {
            if (level.getChunk(area[k], area[k + 1]) != null) far++;
        }
        out.append(String.format("pregen: %d chunks for about %.0f chunks of land; first %d, %d; region centres or strongholds left out %d; "
                + "farthest 4 generated %d; start: %s | status: %s | stop: %s | saved: %s%n",
                n, land, area.length > 0 ? area[0] : 0, area.length > 1 ? area[1] : 0, missing, far, started, status, stopped, saved));
        return n > land && n < 4 * land && area[0] == 0 && area[1] == 0 && missing == 0 && far == 4 && wasRunning
                && !Pregen.running() && saved.startsWith("paused");
    }

    /** The animal crowd limit: breeding and hatching stop at the limit, not before, through the real join event. */
    private static boolean checkCrowding(ServerLevel level, StringBuilder out) {
        int cap = io.github.alexlacy.dominion.DominionConfig.ANIMAL_CROWD.getAsInt();
        BlockPos at = new BlockPos(-30 * 16, 230, 30 * 16);
        // Keep the rig's chunks loaded with entities, the way chunks near a player are.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.setChunkForced((at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, true);
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        // Entity sections load on the server's own schedule; at startup they may not be in yet. Wait a little,
        // and if they still aren't, say so rather than count cows that can't be seen (other worlds cover it).
        long key = net.minecraft.world.level.ChunkPos.pack(at.getX() >> 4, at.getZ() >> 4);
        for (int i = 0; i < 200 && !level.areEntitiesLoaded(key); i++) {
            if (!level.getChunkSource().pollTask()) {
                try { Thread.sleep(10); } catch (InterruptedException e) { break; }
            }
        }
        if (!level.areEntitiesLoaded(key)) {
            out.append("crowding: skipped, the test chunk's entities hadn't loaded at startup\n");
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.setChunkForced((at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, false);
            return true;
        }
        java.util.List<net.minecraft.world.entity.Entity> made = new java.util.ArrayList<>();
        boolean before = true, babyBelowLimit = false, babyAtLimit = true, atLimit = false;
        int countBefore = -1, countAtLimit = -1;
        String hotspot = "none";
        boolean hotOk = false;
        // Below the limit a hatchling joins exactly when the home rules let chickens breed here.
        boolean homeAllows = io.github.alexlacy.dominion.scarcity.GrowthRules.mayBreed(level, at, net.minecraft.world.entity.EntityTypes.CHICKEN);
        try {
            for (int i = 0; i < cap - 2; i++) {
                var cow = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                cow.setPos(at.getX() + (i % 6), at.getY(), at.getZ() + (i / 6));
                cow.setNoGravity(true);
                level.addFreshEntity(cow);
                made.add(cow);
            }
            before = io.github.alexlacy.dominion.scarcity.Crowding.crowded(level, at);
            countBefore = io.github.alexlacy.dominion.scarcity.Crowding.animalsNear(level, at);
            var chick = net.minecraft.world.entity.EntityTypes.CHICKEN.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            chick.setBaby(true);
            chick.setNoGravity(true);
            chick.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            babyBelowLimit = level.addFreshEntity(chick);
            made.add(chick);
            for (int extra = 0; extra < 3 && !io.github.alexlacy.dominion.scarcity.Crowding.crowded(level, at); extra++) {
                var cow = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                cow.setNoGravity(true);
                cow.setPos(at.getX() + 2.5 + extra, at.getY(), at.getZ() + 2.5);
                level.addFreshEntity(cow);
                made.add(cow);
            }
            atLimit = io.github.alexlacy.dominion.scarcity.Crowding.crowded(level, at);
            var chick2 = net.minecraft.world.entity.EntityTypes.CHICKEN.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            chick2.setBaby(true);
            chick2.setNoGravity(true);
            chick2.setPos(at.getX() + 1.5, at.getY(), at.getZ() + 1.5);
            babyAtLimit = level.addFreshEntity(chick2);
            made.add(chick2);
            countAtLimit = io.github.alexlacy.dominion.scarcity.Crowding.animalsNear(level, at);
            var hot = io.github.alexlacy.dominion.log.LagWatch.hotspots(level, 1);
            hotspot = hot.isEmpty() ? "none" : hot.get(0).describe();
            hotOk = !hot.isEmpty() && hot.get(0).mostly().equals("cow") && hot.get(0).mostlyCount() >= 10;
        } finally {
            for (var e : made) e.discard();
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.setChunkForced((at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, false);
        }
        int nearAfter = io.github.alexlacy.dominion.scarcity.Crowding.animalsNear(level, at);
        out.append(String.format("crowding: limit %d; with %d animals (counted %d) crowded %b; a hatchling joins %b (chickens may breed here %b); at the limit (counted %d, crowded %b) a hatchling joins %b; left after clean-up %d%n",
                cap, cap - 2, countBefore, before, babyBelowLimit, homeAllows, countAtLimit, atLimit, babyAtLimit, nearAfter));
        out.append("lag watch: busiest chunk with the herd there: ").append(hotspot).append('\n');
        return cap > 2 && !before && atLimit && babyBelowLimit == homeAllows && !babyAtLimit && hotOk;
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static boolean checkPlaytestLog(StringBuilder out) {
        var dir = io.github.alexlacy.dominion.log.PlaytestLog.dir();
        try {
            var lines = dir == null ? java.util.List.<String>of() : java.nio.file.Files.readAllLines(dir.resolve("claims.csv"));
            long founds = lines.stream().filter(l -> l.contains(",found,")).count(), claims = lines.stream().filter(l -> l.contains(",claim,")).count();
            out.append("playtest log: claims.csv has ").append(founds).append(" foundings and ").append(claims).append(" paid claims\n");
            return founds >= 2 && claims >= 1;
        } catch (java.io.IOException e) {
            out.append("playtest log: no claims.csv (").append(e).append(")\n");
            return false;
        }
    }

    /** Growth, breeding, loot and trade gates at a few region centres, against the preset. */
    /**
     * Wild homes: crop patches, melons and cocoa near the centres of a few home regions. Counts are reported; cocoa
     * in bamboo jungle (on every jungle tree chunk) and at least one crop patch somewhere are required.
     */
    private static boolean checkWildHomes(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        String[][] look = {{"minecraft:snowy_plains", "carrots,potatoes,beetroots"}, {"minecraft:windswept_forest", "sweet_berry_bush"},
                {"minecraft:swamp", "melon"}, {"minecraft:bamboo_jungle", "cocoa"}};
        int crops = 0, cocoa = -1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (String[] l : look) {
            var region = plan.regions().stream().filter(r -> r.biome().equals(l[0])).findFirst().orElse(null);
            if (region == null) continue;
            java.util.Set<String> want = java.util.Set.of(l[1].split(","));
            int n = 0, cx0 = ((int) region.x()) >> 4, cz0 = ((int) region.z()) >> 4;
            for (int cx = cx0 - 4; cx <= cx0 + 4; cx++) {
                for (int cz = cz0 - 4; cz <= cz0 + 4; cz++) {
                    ChunkAccess chunk = level.getChunk(cx, cz);
                    for (int x = cx << 4; x < (cx << 4) + 16; x++) {
                        for (int z = cz << 4; z < (cz << 4) + 16; z++) {
                            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
                            for (int y = top + 1; y > top - 32; y--) {
                                BlockState st = chunk.getBlockState(pos.set(x, y, z));
                                if (want.contains(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath())) n++;
                            }
                        }
                    }
                }
            }
            out.append(String.format("wild homes: %s near the %s centre: %d blocks in 81 chunks%n", l[1], io.github.alexlacy.dominion.claims.Claims.shortName(l[0]), n));
            if (l[1].equals("cocoa")) cocoa = n;
            else crops += n;
        }
        boolean ok = crops > 0 && cocoa != 0;
        if (!ok) out.append("wild homes: no wild crops found, or no cocoa in bamboo jungle\n");
        return ok;
    }

    /** A frozen start: water set out in the frozen band freezes whatever the weather, so a pond is a renewable ice source. */
    private static boolean checkFreezing(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        var region = plan.regions().stream().filter(r -> r.biome().equals("minecraft:snowy_plains")).findFirst().orElse(null);
        if (region == null) return true;
        int x = (int) region.x(), z = (int) region.z();
        level.getChunk(x >> 4, z >> 4);
        BlockPos water = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        BlockState before = level.getBlockState(water);
        level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        level.tickPrecipitation(water);
        boolean frozen = level.getBlockState(water).is(Blocks.ICE);
        level.setBlockAndUpdate(water, before);
        out.append("frozen start: water at ").append(water.toShortString()).append(" in snowy plains, ").append(level.isRaining() ? "raining" : "clear weather").append(": ")
                .append(frozen ? "froze" : "DID NOT FREEZE").append('\n');
        return frozen;
    }

    private static boolean checkScarcity(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        boolean ok = true;
        var loc = io.github.alexlacy.dominion.scarcity.GrowthRules.locator(level);
        if (loc == null) {
            out.append("scarcity: rules not active in a Dominion world\n");
            return false;
        }
        var scarcity = io.github.alexlacy.dominion.scarcity.GrowthRules.scarcity();
        java.util.Map<String, net.minecraft.world.level.block.state.BlockState> plants = new java.util.LinkedHashMap<>();
        plants.put("wheat", net.minecraft.world.level.block.Blocks.WHEAT.defaultBlockState());
        plants.put("melon", net.minecraft.world.level.block.Blocks.MELON_STEM.defaultBlockState());
        plants.put("potato", net.minecraft.world.level.block.Blocks.POTATOES.defaultBlockState());
        plants.put("cactus", net.minecraft.world.level.block.Blocks.CACTUS.defaultBlockState());
        plants.put("jungle tree", net.minecraft.world.level.block.Blocks.JUNGLE_SAPLING.defaultBlockState());
        plants.put("spruce tree", net.minecraft.world.level.block.Blocks.SPRUCE_SAPLING.defaultBlockState());
        int checked = 0, wrong = 0;
        for (String biome : new String[] {"minecraft:jungle", "minecraft:desert", "minecraft:snowy_plains", "minecraft:plains", "minecraft:taiga"}) {
            var region = plan.regions().stream().filter(r -> r.biome().equals(biome)).findFirst().orElse(null);
            if (region == null) continue;
            BlockPos pos = new BlockPos((int) region.x(), 64, (int) region.z());
            var place = loc.at(region.x(), region.z());
            StringBuilder grows = new StringBuilder();
            for (var e : plants.entrySet()) {
                boolean may = io.github.alexlacy.dominion.scarcity.GrowthRules.mayGrow(level, pos, e.getValue());
                boolean expect = io.github.alexlacy.dominion.core.Scarcity.isHome(
                        scarcity.growHomes(io.github.alexlacy.dominion.scarcity.GrowthRules.id(e.getValue())), place.biome(), place.band());
                checked++;
                if (may != expect) wrong++;
                if (may) grows.append(grows.isEmpty() ? "" : ", ").append(e.getKey());
            }
            boolean cows = io.github.alexlacy.dominion.scarcity.GrowthRules.mayBreed(level, pos, net.minecraft.world.entity.EntityTypes.COW);
            // A chick from a thrown egg is held to the same home rule as breeding.
            var chick = net.minecraft.world.entity.EntityTypes.CHICKEN.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            boolean chickStays = false;
            if (chick != null) {
                chick.setAge(-24000);
                int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
                chick.snapTo(pos.getX() + 0.5, top, pos.getZ() + 0.5, 0, 0);
                chickStays = level.addFreshEntity(chick) && !chick.isRemoved();
                boolean chickensHome = io.github.alexlacy.dominion.scarcity.GrowthRules.mayBreed(level, pos, net.minecraft.world.entity.EntityTypes.CHICKEN);
                if (chickStays != chickensHome) wrong++;
                chick.discard();
            }
            var loot = new java.util.ArrayList<>(java.util.List.of(
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CACTUS),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD)));
            io.github.alexlacy.dominion.scarcity.HomeOnlyLoot.filter(loot, loc, region.x(), region.z());
            // Emerald, the villagers' currency, drops everywhere though it is an ore good of the redstone vein.
            if (loot.stream().noneMatch(st -> st.getItem() == net.minecraft.world.item.Items.EMERALD)) wrong++;
            boolean fleshKept = loot.stream().anyMatch(st -> st.getItem() == net.minecraft.world.item.Items.ROTTEN_FLESH);
            boolean cactusKept = loot.stream().anyMatch(st -> st.getItem() == net.minecraft.world.item.Items.CACTUS);
            if (!fleshKept || cactusKept != place.band().equals("arid")) wrong++;
            out.append(String.format("scarcity: %s (%s band): grows %s; cows breed: %s; an egg's chick stays: %s; loot kept: %s%n",
                    io.github.alexlacy.dominion.claims.Claims.shortName(biome), place.band(), grows, cows, chickStays,
                    loot.stream().map(st -> st.getItem().toString()).toList()));
        }
        if (checked == 0 || wrong > 0) {
            out.append("scarcity: ").append(wrong).append(" of ").append(checked).append(" growth and loot answers were wrong\n");
            ok = false;
        }

        // A wandering trader keeps none of the homed items it would sell (emerald, the currency it pays in, is open).
        var region = plan.regions().get(0);
        var trader = new net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader(net.minecraft.world.entity.EntityTypes.WANDERING_TRADER, level);
        trader.setPos(region.x(), 80, region.z());
        int offered = trader.getOffers().size();
        int removed = io.github.alexlacy.dominion.scarcity.TradeRules.filter(trader);
        long homedLeft = trader.getOffers().stream()
                .filter(o -> loc.homesHere(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(o.getResult().getItem()).toString(), scarcity) != null).count();
        out.append("scarcity: wandering trader offered ").append(offered).append(" trades, ").append(removed)
                .append(" removed as homed goods, ").append(homedLeft).append(" homed left\n");
        if (offered == 0 || homedLeft > 0) ok = false;

        // The Nether and the End are nobody's home: their loot keeps no homed item.
        var netherLoot = new java.util.ArrayList<>(java.util.List.of(
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_NUGGET),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH)));
        io.github.alexlacy.dominion.scarcity.HomeOnlyLoot.filterAll(netherLoot);
        boolean netherOk = netherLoot.size() == 1 && netherLoot.get(0).getItem() == net.minecraft.world.item.Items.ROTTEN_FLESH;
        out.append("scarcity: nether and end loot keeps ").append(netherLoot.stream().map(st -> st.getItem().toString()).toList())
                .append(netherOk ? " ok" : " FAIL").append('\n');
        if (!netherOk) ok = false;

        // At home, a mob's finite drops are thinned: half the iron, no gold ingots (nuggets only); renewable homed
        // goods (carrots) and open items are kept whole.
        var mobLoot = new java.util.ArrayList<>(java.util.List.of(
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_NUGGET, 2),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH, 3),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CARROT, 2)));
        io.github.alexlacy.dominion.scarcity.HomeOnlyLoot.thinMobDrops(mobLoot, level.getRandom());
        java.util.Map<String, Integer> left = new java.util.TreeMap<>();
        mobLoot.forEach(st -> left.merge(st.getItem().toString(), st.getCount(), Integer::sum));
        boolean thinOk = left.getOrDefault("minecraft:iron_ingot", 0) == 2 && !left.containsKey("minecraft:gold_ingot")
                && left.getOrDefault("minecraft:gold_nugget", 0) == 1 && left.getOrDefault("minecraft:rotten_flesh", 0) == 3
                && left.getOrDefault("minecraft:carrot", 0) == 2;
        out.append("scarcity: a mob killed at home drops ").append(left).append(thinOk ? " ok" : " FAIL").append('\n');
        if (!thinOk) ok = false;
        return ok;
    }

    /** For a vein with little ore: what its box is made of, and whether its chunk holds a vein structure start. */
    private static String whyEmpty(ServerLevel level, OreVeinPiece.Shape shape) {
        var box = shape.box();
        Map<String, Integer> made = new TreeMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x += 2) {
            for (int z = box.minZ(); z <= box.maxZ(); z += 2) {
                for (int y = box.minY(); y <= box.maxY(); y += 2) {
                    String id = level.getBlockState(pos.set(x, y, z)).getBlock().getDescriptionId().replace("block.minecraft.", "");
                    made.merge(id, 1, Integer::sum);
                }
            }
        }
        StringBuilder top = new StringBuilder();
        made.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5)
                .forEach(e -> top.append(e.getKey()).append('=').append(e.getValue()).append(' '));
        ChunkAccess centre = level.getChunk(shape.x() >> 4, shape.z() >> 4);
        long starts = centre.getAllStarts().keySet().stream().filter(st -> st instanceof OreVeinStructure).count();
        return "box: " + top + "; vein starts in centre chunk: " + starts + ", biome there: "
                + level.getBiome(new BlockPos(shape.x(), shape.y(), shape.z())).unwrapKey().map(Object::toString).orElse("?");
    }

    /**
     * Ore blocks of this type inside a vein's box (the redstone vein's emerald too), how many of them sit within 4
     * blocks of the ground, and how many are the carried ore (emerald).
     */
    private static int[] countVein(ServerLevel level, OreVeinPiece.Shape shape, String ore) {
        var box = shape.box();
        int total = 0, nearSurface = 0, second = 0;
        String carried = OreVeinPiece.MIXED.get(ore);
        // Tin's blocks come from the tin mod (or the dev stand-in), whatever they're called.
        net.minecraft.world.level.block.Block[] tin = ore.equals("tin") ? TinOre.blocks() : null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                ChunkAccess chunk = level.getChunk(cx, cz);
                for (int x = Math.max(box.minX(), cx << 4); x <= Math.min(box.maxX(), (cx << 4) + 15); x++) {
                    for (int z = Math.max(box.minZ(), cz << 4); z <= Math.min(box.maxZ(), (cz << 4) + 15); z++) {
                        int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
                        for (int y = box.minY(); y <= box.maxY(); y++) {
                            BlockState s = chunk.getBlockState(pos.set(x, y, z));
                            boolean isTin = tin != null && (s.is(tin[0]) || s.is(tin[1]));
                            if (isOre(s) || isTin) {
                                if (y > ground - 4) nearSurface++;
                                String id = s.getBlock().getDescriptionId();
                                if (isTin || id.contains(ore + "_ore")) total++;
                                if (carried != null && id.contains(carried + "_ore")) {
                                    total++;
                                    second++;
                                }
                            }
                        }
                    }
                }
            }
        }
        return new int[] {total, nearSurface, second};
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
