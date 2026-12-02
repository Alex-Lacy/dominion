import io.github.alexlacy.dominion.core.*;
import io.github.alexlacy.dominion.planner.*;
import java.nio.file.*;
import java.util.*;

/**
 * Trade and scarcity simulation on real planned worlds, using the mod's own planner, survey, price and
 * tribute code. Players found, grow one cell a turn, and every claim's price is classified:
 * can the buyer make the foreign goods themselves, can someone else, or can nobody?
 * At 9, 25, 50 and F cells it also measures what each player has and lacks from a basket of needs.
 *
 * Run it with tools/trade-sim.sh <players> <worlds> [compact|seeker]. -Dold=true prices claims the way they
 * were before foreign goods had to take a trade, for comparison; -Ditems=N lists the N most asked foreign goods.
 * The basket of needs and its season values are this tool's own estimate (ore needs from docs/ORE_ECONOMY.md
 * times the item values in economy.txt, and round numbers for wood, food and materials).
 */
public class TradeSim {
    static Economy eco;
    static Scarcity sc;
    static final String[] ORES = {"coal", "iron", "copper", "gold", "redstone", "lapis", "diamond"};

    /** A need: name, season demand in VP, and the items any one of which meets it. */
    record Need(String name, double vp, List<String> items) {}

    static final List<Need> BASKET = List.of(
            new Need("coal", 90, List.of("minecraft:coal")),
            new Need("iron", 144, List.of("minecraft:raw_iron")),
            new Need("copper", 36, List.of("minecraft:raw_copper")),
            new Need("gold", 87.5, List.of("minecraft:raw_gold")),
            new Need("redstone", 30, List.of("minecraft:redstone")),
            new Need("lapis", 32, List.of("minecraft:lapis_lazuli")),
            new Need("diamond", 200, List.of("minecraft:diamond")),
            new Need("wood", 160, List.of("minecraft:oak_log", "minecraft:birch_log", "minecraft:spruce_log", "minecraft:jungle_log",
                    "minecraft:acacia_log", "minecraft:dark_oak_log", "minecraft:mangrove_log", "minecraft:cherry_log",
                    "minecraft:pale_oak_log", "minecraft:poplar_log")),
            new Need("grain", 30, List.of("minecraft:wheat")),
            new Need("fruit", 20, List.of("minecraft:melon", "minecraft:sweet_berries", "minecraft:glow_berries")),
            new Need("sweet", 20, List.of("minecraft:honey_bottle")),
            new Need("sugar cane", 15, List.of("minecraft:sugar_cane")),
            new Need("sand", 30, List.of("minecraft:sand")),
            new Need("leather", 18, List.of("minecraft:leather")),
            new Need("wool", 9, List.of("minecraft:white_wool")),
            new Need("slime", 18, List.of("minecraft:slime_ball")),
            new Need("clay", 20, List.of("minecraft:clay_ball")));

    static final class World {
        ContinentPlan plan;
        ClaimSurvey survey;
        ClaimLayout layout;
        HomeLocator loc;
        ClaimQuote quotes;
        ClaimMap map = new ClaimMap();
        List<CellPos> cells = new ArrayList<>();
        Map<CellPos, Set<String>> veinAt = new HashMap<>();
        int cb;
        double[][] flow;

        World(long seed, int players) {
            plan = ContinentPlan.create(seed, PlannerConfig.forPlayers(players, 1.0, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS));
            survey = ClaimSurvey.create(plan, players);
            layout = survey.layout();
            cb = layout.cellBlocks();
            loc = new HomeLocator(plan, eco);
            quotes = Boolean.getBoolean("old") ? new ClaimQuote(survey, eco, new ClaimPricing(PriceConfig.defaults()), seed) : new ClaimQuote(survey, eco, new ClaimPricing(PriceConfig.defaults()), seed, sc);
            quotes.setOpenSea(() -> false);
            int r = (int) Math.ceil(plan.borderSide() / 2 / cb) + 1;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                CellPos c = new CellPos(x, z);
                if (survey.cell(c).claimable()) cells.add(c);
            }
            plan.veinChunks().forEach((ore, set) -> {
                for (long p : set) {
                    int bx = ContinentPlan.unpackX(p) * 16 + 8, bz = ContinentPlan.unpackZ(p) * 16 + 8;
                    veinAt.computeIfAbsent(new CellPos(Math.floorDiv(bx, cb), Math.floorDiv(bz, cb)), k -> new TreeSet<>()).add(ore);
                }
            });
        }

        boolean land(CellPos c) {
            return survey.cell(c).landShare() >= 0.5;
        }

        Holdings holding(Collection<CellPos> cs) {
            return Holdings.of(cs, survey, eco);
        }
    }

    static boolean meets(Holdings h, Need n) {
        for (String it : n.items) if (h.makes(it, sc)) return true;
        return false;
    }

    static boolean open(String item) {
        return sc.makeHomes(item) == null;
    }

    // ---- tallies
    static final String[] STAGES = {"claims 3-9", "claims 10-24", "claims 25-49", "claims 50-99", "claims 100+"};
    static int stage(int k) {
        return k < 10 ? 0 : k < 25 ? 1 : k < 50 ? 2 : k < 100 ? 3 : 4;
    }
    static long[][] slotTally = new long[5][5]; // stage x {self, open, trade, blocked, noForeign}
    static double[][] vpTally = new double[5][5];
    static Map<Integer, List<double[]>> snaps = new TreeMap<>(); // cells -> rows {lacks, lackVp, exportPower, importBill, pairsOk, pairsAll, balanceSum, selfSufficient, nothingToOffer}
    static Map<String, int[]> needLack = new LinkedHashMap<>();
    static List<String> startRows = new ArrayList<>();
    static int worlds, stuck;
    static double claimVpTotal, foreignVpTotal;
    static long claimsTotal, tradeSlots, monopolySlots;
    static List<Double> soldShare = new ArrayList<>(), tradeBal = new ArrayList<>(), soldVp = new ArrayList<>(), boughtVp = new ArrayList<>();
    static long neverAsked, pairsAll, pairsBoth, pairsOne;
    static double pairBal;
    static Map<String, long[]> itemTally = new TreeMap<>();
    static long veinCells, landCellsN, cellBlocksSum, fSum;

    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]);
        int players = Integer.parseInt(a[1]), seeds = Integer.parseInt(a[2]);
        String policy = a[3];
        eco = Economy.parse(Files.readString(root.resolve("src/main/resources/data/dominion/economy/economy.txt")));
        sc = Scarcity.parse(Files.readString(root.resolve("src/main/resources/data/dominion/economy/scarcity.txt")));
        for (long seed = 1; seed <= seeds; seed++) run(seed, players, policy);
        report(players, policy);
    }

    static void run(long seed, int players, String policy) {
        World w = new World(seed * 7919 + 13, players);
        w.flow = new double[players][players];
        Random rng = new Random(seed);
        List<UUID> ids = new ArrayList<>();
        Map<UUID, CellPos> start = new HashMap<>();
        List<CellPos> landCells = w.cells.stream().filter(w::land).toList();
        for (int p = 0; p < players; p++) {
            UUID id = new UUID(seed, p);
            boolean ok = false;
            for (int t = 0; t < 4000 && !ok; t++) {
                CellPos c = landCells.get(rng.nextInt(landCells.size()));
                boolean all = true;
                for (int dx = -1; dx <= 1 && all; dx++) for (int dz = -1; dz <= 1; dz++) {
                    CellPos n = new CellPos(c.x() + dx, c.z() + dz);
                    if (!w.survey.cell(n).claimable() || !w.land(n)) { all = false; break; }
                }
                if (all && w.map.found(id, c, w.layout.foundingGapCells()) == ClaimMap.Result.OK) {
                    ok = true;
                    start.put(id, c);
                }
            }
            if (!ok) { stuck++; return; }
            ids.add(id);
        }
        worlds++;
        veinCells += w.veinAt.size(); landCellsN += landCells.size(); cellBlocksSum += w.cb; fSum += Math.round(w.layout.fairShare());
        int F = (int) Math.round(w.layout.fairShare());
        Set<Integer> marks = new TreeSet<>(List.of(9, 25, 50));
        Set<CellPos> claimable = new HashSet<>(w.cells);
        snapshot(w, ids, 9);
        for (UUID id : ids) startRow(w, id, start.get(id));
        boolean any = true;
        Set<UUID> done = new HashSet<>();
        while (any) {
            any = false;
            for (UUID id : ids) {
                if (done.contains(id)) continue;
                Set<CellPos> mine = w.map.cellsOf(id);
                if (mine.size() >= F) { done.add(id); continue; }
                Holdings h = w.holding(mine);
                CellPos s = start.get(id), best = null;
                double bestScore = Double.MAX_VALUE;
                for (CellPos c : mine) for (CellPos n : c.edgeNeighbours()) {
                    if (!claimable.contains(n) || w.map.owner(n).isPresent()) continue;
                    double d = Math.hypot(n.x() - s.x(), n.z() - s.z()) + rng.nextDouble() * 0.01;
                    if (policy.equals("seeker")) {
                        if (!w.veinAt.getOrDefault(n, Set.of()).isEmpty()) d -= 6;
                        HomeLocator.Place p = w.loc.at(n.x() * w.cb + w.cb / 2.0, n.z() * w.cb + w.cb / 2.0);
                        if (!h.biomes().contains(p.biome())) d -= 2;
                    }
                    if (d < bestScore) { bestScore = d; best = n; }
                }
                if (best == null) { done.add(id); continue; }
                ClaimQuote.Quote q = w.quotes.quote(w.map, id, best);
                classify(w, ids, id, h, q);
                w.map.claim(id, best);
                any = true;
            }
            int min = ids.stream().mapToInt(i -> w.map.cellsOf(i).size()).min().getAsInt();
            for (Iterator<Integer> it = marks.iterator(); it.hasNext();) {
                int m = it.next();
                if (m > 9 && min >= m) { snapshot(w, ids, m); it.remove(); }
            }
        }
        snapshot(w, ids, 100);
        int P = players;
        double tot = 0;
        double[] sold = new double[P], bought = new double[P];
        for (int a2 = 0; a2 < P; a2++) for (int b2 = 0; b2 < P; b2++) { tot += w.flow[a2][b2]; sold[b2] += w.flow[a2][b2]; bought[a2] += w.flow[a2][b2]; }
        for (int p = 0; p < P; p++) {
            soldShare.add(tot == 0 ? 0 : sold[p] / (tot / P));
            if (bought[p] > 0 || sold[p] > 0) tradeBal.add(Math.min(sold[p], bought[p]) / Math.max(sold[p], bought[p]));
            soldVp.add(sold[p]); boughtVp.add(bought[p]);
            if (sold[p] == 0) neverAsked++;
            for (int o = p + 1; o < P; o++) {
                double x = w.flow[p][o], y = w.flow[o][p];
                pairsAll++;
                if (x > 0 && y > 0) { pairsBoth++; pairBal += Math.min(x, y) / Math.max(x, y); }
                else if (x > 0 || y > 0) pairsOne++;
            }
        }
    }

    static void classify(World w, List<UUID> ids, UUID buyer, Holdings h, ClaimQuote.Quote q) {
        int k = q.claimNumber();
        if (k < 3) return;
        int st = stage(k);
        claimsTotal++;
        claimVpTotal += q.vp();
        boolean hadForeign = false;
        for (TributePicker.Slot s : q.slots()) {
            if (!s.foreign()) continue;
            hadForeign = true;
            foreignVpTotal += s.vpPaid();
            int cls;
            if (open(s.item())) cls = 1;
            else if (h.makes(s.item(), sc)) cls = 0;
            else {
                cls = 3;
                List<Integer> sellers = new ArrayList<>();
                for (int o = 0; o < ids.size(); o++) if (!ids.get(o).equals(buyer) && w.holding(w.map.cellsOf(ids.get(o))).makes(s.item(), sc)) sellers.add(o);
                if (!sellers.isEmpty()) {
                    cls = 2;
                    tradeSlots++;
                    if (sellers.size() == 1) monopolySlots++;
                    int b = ids.indexOf(buyer);
                    for (int o : sellers) w.flow[b][o] += s.vpPaid() / sellers.size();
                }
            }
            itemTally.computeIfAbsent(s.item().substring(10), x -> new long[4])[cls]++;
            slotTally[st][cls]++;
            vpTally[st][cls] += s.vpPaid();
        }
        if (!hadForeign) slotTally[st][4]++;
    }

    static void snapshot(World w, List<UUID> ids, int label) {
        List<Holdings> hs = ids.stream().map(i -> w.holding(w.map.cellsOf(i))).toList();
        int P = ids.size();
        boolean[][] has = new boolean[P][BASKET.size()];
        for (int p = 0; p < P; p++) for (int g = 0; g < BASKET.size(); g++) has[p][g] = meets(hs.get(p), BASKET.get(g));
        for (int p = 0; p < P; p++) {
            int lacks = 0;
            double importBill = 0, export = 0;
            for (int g = 0; g < BASKET.size(); g++) {
                Need n = BASKET.get(g);
                int havers = 0;
                for (int o = 0; o < P; o++) if (has[o][g]) havers++;
                if (!has[p][g]) { lacks++; importBill += n.vp; }
                else export += n.vp * (P - havers) / (double) havers;
                if (label == 100) {
                    int[] t = needLack.computeIfAbsent(n.name, x -> new int[3]);
                    if (p == 0) { t[1] += P; if (havers == 0) t[2]++; }
                    if (!has[p][g]) t[0]++;
                }
            }
            int ok = 0;
            double bal = 0;
            for (int o = 0; o < P; o++) {
                if (o == p) continue;
                double give = 0, take = 0;
                for (int g = 0; g < BASKET.size(); g++) {
                    if (has[p][g] && !has[o][g]) give += BASKET.get(g).vp;
                    if (has[o][g] && !has[p][g]) take += BASKET.get(g).vp;
                }
                if (give > 0 && take > 0) { ok++; bal += Math.min(give, take) / Math.max(give, take); }
            }
            snaps.computeIfAbsent(label, x -> new ArrayList<>()).add(new double[] {lacks, importBill, export, ok, P - 1, bal,
                    lacks == 0 ? 1 : 0, export == 0 ? 1 : 0});
        }
    }

    static void startRow(World w, UUID id, CellPos s) {
        Holdings h = w.holding(w.map.cellsOf(id));
        double v = 0;
        int n = 0;
        for (Need need : BASKET) if (meets(h, need)) { v += need.vp; n++; }
        startRows.add(String.join(",", w.loc.at(s.x() * w.cb + w.cb / 2.0, s.z() * w.cb + w.cb / 2.0).biome().substring(10),
                String.valueOf(n), String.valueOf(v), String.join("+", h.ores())));
    }

    static void report(int players, String policy) {
        System.out.printf("== %d players, %d worlds (%d could not place starts), policy %s%n", players, worlds, stuck, policy);
        System.out.printf("avg claim price %.1f VP, foreign share of spend %.1f%%%n", claimVpTotal / Math.max(1, claimsTotal), 100 * foreignVpTotal / Math.max(1, claimVpTotal));
        System.out.println("stage | foreign slots | buyer makes it | open to all | trade | blocked | (VP: self/open/trade/blocked)");
        for (int s = 0; s < 5; s++) {
            long tot = slotTally[s][0] + slotTally[s][1] + slotTally[s][2] + slotTally[s][3];
            if (tot == 0) continue;
            double vt = vpTally[s][0] + vpTally[s][1] + vpTally[s][2] + vpTally[s][3];
            System.out.printf("%s | %d | %.0f%% | %.0f%% | %.0f%% | %.0f%% | %.0f/%.0f/%.0f/%.0f%n", STAGES[s], tot,
                    100.0 * slotTally[s][0] / tot, 100.0 * slotTally[s][1] / tot, 100.0 * slotTally[s][2] / tot, 100.0 * slotTally[s][3] / tot,
                    100 * vpTally[s][0] / vt, 100 * vpTally[s][1] / vt, 100 * vpTally[s][2] / vt, 100 * vpTally[s][3] / vt);
        }
        long nf = 0, withF = 0;
        for (int s2 = 0; s2 < 5; s2++) { nf += slotTally[s2][4]; withF += slotTally[s2][0] + slotTally[s2][1] + slotTally[s2][2] + slotTally[s2][3]; }
        System.out.printf("claims (3 on) with no foreign part: %.1f%%; by stage:", 100.0 * nf / Math.max(1, nf + withF));
        for (int s2 = 0; s2 < 5; s2++) { long t = slotTally[s2][0] + slotTally[s2][1] + slotTally[s2][2] + slotTally[s2][3] + slotTally[s2][4]; if (t > 0) System.out.printf(" %s %.0f%%", STAGES[s2], 100.0 * slotTally[s2][4] / t); }
        System.out.println();
        Collections.sort(soldShare);
        int ns = soldShare.size();
        System.out.printf("tribute trade per player over the game: sold avg %.0f VP, bought avg %.0f VP; share of an equal split sold: min %.2f, p10 %.2f, median %.2f, p90 %.2f, max %.2f; gini %.2f; never asked for anything %.1f%%%n",
                soldVp.stream().mapToDouble(x -> x).average().orElse(0), boughtVp.stream().mapToDouble(x -> x).average().orElse(0),
                soldShare.get(0), soldShare.get(ns / 10), soldShare.get(ns / 2), soldShare.get(ns * 9 / 10), soldShare.get(ns - 1), gini(soldShare), 100.0 * neverAsked / ns);
        System.out.printf("a player's sold/bought balance (1 = even): avg %.2f; pairs trading both ways %.0f%%, one way %.0f%%, not at all %.0f%%; two-way pair balance avg %.2f%n",
                tradeBal.stream().mapToDouble(x -> x).average().orElse(0), 100.0 * pairsBoth / pairsAll, 100.0 * pairsOne / pairsAll, 100.0 * (pairsAll - pairsBoth - pairsOne) / pairsAll, pairsBoth == 0 ? 0 : pairBal / pairsBoth);
        System.out.printf("foreign goods only one player can supply: %.0f%% of asks%n", 100.0 * monopolySlots / Math.max(1, tradeSlots));
        System.out.println("cells | players | avg lacks (of " + BASKET.size() + ") | import bill VP avg/min/max | export power avg/min/max | pairs that can trade | avg balance | self-sufficient | nothing to offer | export gini");
        snaps.forEach((label, rows) -> {
            double[] sum = new double[8];
            double minI = 1e9, maxI = 0, minE = 1e9, maxE = 0;
            List<Double> ex = new ArrayList<>();
            for (double[] r : rows) {
                for (int i = 0; i < 8; i++) sum[i] += r[i];
                minI = Math.min(minI, r[1]); maxI = Math.max(maxI, r[1]);
                minE = Math.min(minE, r[2]); maxE = Math.max(maxE, r[2]);
                ex.add(r[2]);
            }
            int n = rows.size();
            System.out.printf("%s | %d | %.1f | %.0f/%.0f/%.0f | %.0f/%.0f/%.0f | %.0f%% | %.2f | %.1f%% | %.1f%% | %.2f%n", label == 100 ? "end" : label.toString(), n,
                    sum[0] / n, sum[1] / n, minI, maxI, sum[2] / n, minE, maxE, 100 * sum[3] / sum[4], sum[3] == 0 ? 0 : sum[5] / sum[3],
                    100 * sum[6] / n, 100 * sum[7] / n, gini(ex));
        });
        System.out.println("need | players lacking it at F | worlds where nobody has it");
        needLack.forEach((k, v) -> System.out.printf("%s | %.0f%% | %d%n", k, 100.0 * v[0] / v[1], v[2]));
        System.out.printf("avg per world: cell %d blocks, F %d cells, %d land cells, %d vein cells%n", cellBlocksSum / worlds, fSum / worlds, landCellsN / worlds, veinCells / worlds);
        System.out.println("foreign item | asked | buyer makes it | open | trade | blocked");
        itemTally.entrySet().stream().sorted((x, y) -> Long.compare(sum(y.getValue()), sum(x.getValue()))).limit(Integer.getInteger("items", 25)).forEach(e -> { long[] t = e.getValue(); long n = sum(t); System.out.printf("%s | %d | %.0f%% | %.0f%% | %.0f%% | %.0f%%%n", e.getKey(), n, 100.0 * t[0] / n, 100.0 * t[1] / n, 100.0 * t[2] / n, 100.0 * t[3] / n); });
        // starts
        Map<String, double[]> byBiome = new TreeMap<>();
        for (String r : startRows) {
            String[] f = r.split(",", -1);
            double[] t = byBiome.computeIfAbsent(f[0], x -> new double[4]);
            t[0]++; t[1] += Double.parseDouble(f[1]); t[2] += Double.parseDouble(f[2]); if (!f[3].isEmpty()) t[3]++;
        }
        System.out.println("start biome | starts | avg needs met at start | avg VP of needs met | share with a vein in the 3x3");
        byBiome.forEach((k, t) -> System.out.printf("%s | %.0f | %.1f | %.0f | %.0f%%%n", k, t[0], t[1] / t[0], t[2] / t[0], 100 * t[3] / t[0]));
    }

    static long sum(long[] t) { long n = 0; for (long v : t) n += v; return n; }

    static double gini(List<Double> v) {
        List<Double> s = new ArrayList<>(v);
        Collections.sort(s);
        double cum = 0, tot = 0;
        int n = s.size();
        for (int i = 0; i < n; i++) { cum += (i + 1) * s.get(i); tot += s.get(i); }
        return tot == 0 ? 0 : (2 * cum) / (n * tot) - (n + 1.0) / n;
    }
}
