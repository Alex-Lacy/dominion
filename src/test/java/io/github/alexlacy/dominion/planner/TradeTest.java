package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.ClaimPricing;
import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.PriceConfig;
import io.github.alexlacy.dominion.core.Scarcity;
import io.github.alexlacy.dominion.core.TributePicker;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The three conditions for trade, on real planned worlds with players founding and growing:
 * a claim price only asks for goods the buyer can't make and someone else can (difference), every player is
 * asked for their goods about as often as any other (nobody has nothing to sell), and two players buy from
 * each other in like amounts (equal value). docs/TRADE.md has the reasoning.
 */
class TradeTest {
    /** A world with players founded at random and grown one cell a turn, every claim priced by the mod's own code. */
    static final class Game {
        final Economy eco;
        final Scarcity scarcity;
        final ClaimSurvey survey;
        final ClaimQuote quotes;
        final ClaimMap map = new ClaimMap();
        final List<UUID> players = new ArrayList<>();
        /** sold[buyer][seller]: VP of goods the buyer was asked for that the seller makes, split over sellers. */
        final double[][] flow;
        int foreignSlots, claimsFromThree, claimsWithoutForeign;

        Game(long seed, int count) throws Exception {
            eco = ClaimSurveyTest.economy();
            scarcity = ScarcityTest.scarcity();
            ContinentPlan plan = ContinentPlan.create(seed, ClaimSurveyTest.world(count, 1));
            survey = ClaimSurvey.create(plan, count);
            quotes = new ClaimQuote(survey, eco, new ClaimPricing(PriceConfig.defaults()), seed, scarcity);
            quotes.setOpenSea(() -> false);
            flow = new double[count][count];
            Random rng = new Random(seed);
            int r = (int) (plan.borderSide() / 2 / survey.layout().cellBlocks());
            for (int tries = 0; players.size() < count && tries < 20000; tries++) {
                CellPos c = new CellPos(rng.nextInt(2 * r + 1) - r, rng.nextInt(2 * r + 1) - r);
                boolean land = true;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        ClaimSurvey.CellInfo info = survey.cell(new CellPos(c.x() + dx, c.z() + dz));
                        land &= info.claimable() && info.landShare() >= 0.5;
                    }
                }
                UUID id = new UUID(seed, players.size());
                if (land && map.found(id, c, survey.layout().foundingGapCells()) == ClaimMap.Result.OK) players.add(id);
            }
            assertEquals(count, players.size(), "every player found a start");
        }

        Holdings holdings(UUID player) {
            return Holdings.of(map.cellsOf(player), survey, eco);
        }

        /** Everyone claims the free cell nearest their land's middle, in turn, until they hold this many cells. */
        void grow(int cells) {
            boolean any = true;
            while (any) {
                any = false;
                for (int p = 0; p < players.size(); p++) {
                    UUID id = players.get(p);
                    Set<CellPos> mine = map.cellsOf(id);
                    if (mine.size() >= cells) continue;
                    double mx = mine.stream().mapToInt(CellPos::x).average().orElse(0), mz = mine.stream().mapToInt(CellPos::z).average().orElse(0);
                    CellPos best = null;
                    double bestD = Double.MAX_VALUE;
                    for (CellPos c : mine) {
                        for (CellPos n : c.edgeNeighbours()) {
                            if (map.owner(n).isPresent() || !survey.cell(n).claimable()) continue;
                            double d = Math.hypot(n.x() - mx, n.z() - mz);
                            if (d < bestD || (d == bestD && (n.x() < best.x() || (n.x() == best.x() && n.z() < best.z())))) {
                                bestD = d;
                                best = n;
                            }
                        }
                    }
                    if (best == null) continue;
                    ClaimQuote.Quote q = quotes.quote(map, id, best);
                    assertTrue(q.ok(), q.check().toString());
                    check(p, q);
                    map.claim(id, best);
                    any = true;
                }
            }
        }

        private void check(int buyer, ClaimQuote.Quote q) {
            assertFalse(q.slots().isEmpty(), "claim " + q.claimNumber() + " has a price");
            Holdings mine = holdings(players.get(buyer));
            boolean foreign = false;
            for (TributePicker.Slot s : q.slots()) {
                if (!s.foreign()) continue;
                foreign = true;
                foreignSlots++;
                assertTrue(q.claimNumber() >= 3, "no foreign goods before claim 3");
                assertNotNull(scarcity.makeHomes(s.item()), s.item() + " can be had anywhere, so nobody trades for it");
                assertFalse(mine.makes(s.item(), scarcity), "claim " + q.claimNumber() + " asks for " + s.item() + ", which the buyer makes at home");
                List<Integer> sellers = new ArrayList<>();
                for (int o = 0; o < players.size(); o++) {
                    if (o != buyer && holdings(players.get(o)).makes(s.item(), scarcity)) sellers.add(o);
                }
                assertFalse(sellers.isEmpty(), "claim " + q.claimNumber() + " asks for " + s.item() + ", which nobody can supply");
                for (int o : sellers) flow[buyer][o] += s.vpPaid() / sellers.size();
            }
            if (q.claimNumber() >= 3) {
                claimsFromThree++;
                if (!foreign) claimsWithoutForeign++;
            }
        }

        double sold(int p) {
            double s = 0;
            for (double[] row : flow) s += row[p];
            return s;
        }

        double bought(int p) {
            double s = 0;
            for (double v : flow[p]) s += v;
            return s;
        }
    }

    @Test
    void foreignGoodsAlwaysTakeATradeAndNeverBlockAClaim() throws Exception {
        for (int count : new int[] {2, 4, 8}) {
            for (long seed : new long[] {3, 11, 29}) {
                Game g = new Game(seed, count);
                g.grow(45);
                assertTrue(g.foreignSlots > 0, count + " players, seed " + seed + ": someone was asked for foreign goods");
                System.out.printf("%d players, seed %d: %d foreign slots, all need a trade; %d of %d claims had no supplier yet%n",
                        count, seed, g.foreignSlots, g.claimsWithoutForeign, g.claimsFromThree);
                // With every player founded, someone can nearly always supply something.
                assertTrue(g.claimsWithoutForeign <= 0.1 * g.claimsFromThree, g.claimsWithoutForeign + " of " + g.claimsFromThree + " claims found no supplier");
            }
        }
    }

    @Test
    void aloneThePriceIsAllLocal() throws Exception {
        Game g = new Game(5, 1);
        g.grow(30);
        assertEquals(0, g.foreignSlots, "nobody to trade with, so nothing foreign is asked");
        assertEquals(g.claimsFromThree, g.claimsWithoutForeign);
    }

    @Test
    void everyoneSellsAboutAsMuchAsAnyoneElse() throws Exception {
        for (long seed : new long[] {3, 11, 29, 41, 57}) {
            Game g = new Game(seed, 4);
            g.grow(60);
            double total = 0;
            for (int p = 0; p < 4; p++) total += g.sold(p);
            StringBuilder line = new StringBuilder("seed " + seed + " sold/bought VP:");
            for (int p = 0; p < 4; p++) {
                double share = g.sold(p) / (total / 4);
                line.append(String.format(" %.0f/%.0f", g.sold(p), g.bought(p)));
                // 200 simulated worlds: the least-asked player sells 0.25 of an equal split, 9 in 10 sell over 0.75.
                assertTrue(share > 0.2 && share < 2.5, "seed " + seed + ": player " + p + " sells " + share + " of an equal split");
                assertTrue(g.sold(p) > 0.25 * g.bought(p), "seed " + seed + ": player " + p + " buys " + g.bought(p) + " VP but sells only " + g.sold(p));
            }
            System.out.println(line);
            // Every pair trades both ways: each has something the other lacks.
            for (int a = 0; a < 4; a++) {
                for (int b = a + 1; b < 4; b++) {
                    assertTrue(g.flow[a][b] > 0 && g.flow[b][a] > 0, "seed " + seed + ": players " + a + " and " + b + " trade one way only");
                }
            }
        }
    }

    @Test
    void altarOfferingsKeepAskingForForeignGoodsWhenNobodyIsBuyingLand() throws Exception {
        Game g = new Game(11, 4);
        g.grow(40);
        g.foreignSlots = 0;
        for (int p = 0; p < 4; p++) {
            UUID id = g.players.get(p);
            int claimsBefore = g.map.extraClaims(id);
            Set<Set<Integer>> suppliersAsked = new HashSet<>();
            Set<String> asks = new HashSet<>();
            for (int week = 0; week < 12; week++) {
                ClaimQuote.Quote q = g.quotes.offering(g.map, id, week, 2900 + week);
                // Priced like the next claim of an average cell, and checked by the same rules as a claim's price.
                assertEquals(g.quotes.quote(g.map, id, new CellPos(9999, 9999)).claimNumber(), q.claimNumber());
                double before = g.bought(p);
                g.check(p, q);
                assertTrue(g.bought(p) > before, "player " + p + ", week " + week + ": the offering asks for another player's goods");
                Set<Integer> sellers = new HashSet<>();
                for (TributePicker.Slot s : q.slots()) {
                    if (!s.foreign()) continue;
                    asks.add(s.item());
                    for (int o = 0; o < 4; o++) if (o != p && g.holdings(g.players.get(o)).makes(s.item(), g.scarcity)) sellers.add(o);
                }
                suppliersAsked.add(sellers);
            }
            assertEquals(claimsBefore, g.map.extraClaims(id), "an offering buys no land");
            // Suppliers go on taking turns although no claim is bought, and the goods change from week to week.
            assertTrue(suppliersAsked.size() > 1, "player " + p + " is always sent to the same supplier");
            assertTrue(asks.size() > 1, "player " + p + " is asked for the same thing every week: " + asks);
        }
    }

    @Test
    void aloneAnOfferingIsAllLocal() throws Exception {
        Game g = new Game(5, 1);
        g.grow(20);
        ClaimQuote.Quote q = g.quotes.offering(g.map, g.players.get(0), 3, 2900);
        assertFalse(q.slots().isEmpty());
        assertTrue(q.slots().stream().noneMatch(TributePicker.Slot::foreign));
    }

    @Test
    void anOreTakesItsVeinNotJustItsBiome() throws Exception {
        Economy eco = ClaimSurveyTest.economy();
        Scarcity scarcity = ScarcityTest.scarcity();
        ContinentPlan plan = ContinentPlan.create(7, ClaimSurveyTest.world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        int cb = survey.layout().cellBlocks();
        long chunk = plan.veinChunks().get("diamond").iterator().next();
        CellPos vein = new CellPos(Math.floorDiv(ContinentPlan.unpackX(chunk) * 16 + 8, cb), Math.floorDiv(ContinentPlan.unpackZ(chunk) * 16 + 8, cb));
        Holdings onVein = Holdings.of(Set.of(vein), survey, eco);
        assertTrue(onVein.ores().contains("diamond"));
        assertTrue(onVein.makes("minecraft:diamond", scarcity) && onVein.makes("minecraft:diamond_block", scarcity));

        // A cell of the same biome that no diamond vein reaches: the biome is diamond's home, but there is no diamond.
        String biome = new HomeLocator(plan, eco).at(vein.x() * cb + cb / 2.0, vein.z() * cb + cb / 2.0).biome();
        CellPos bare = null;
        int r = (int) (plan.borderSide() / 2 / cb);
        for (int x = -r; x <= r && bare == null; x++) {
            for (int z = -r; z <= r; z++) {
                CellPos c = new CellPos(x, z);
                Holdings h = Holdings.of(Set.of(c), survey, eco);
                if (h.biomes().contains(biome) && !h.ores().contains("diamond")) {
                    bare = c;
                    break;
                }
            }
        }
        assertNotNull(bare, "some " + biome + " cell has no diamond vein");
        Holdings offVein = Holdings.of(Set.of(bare), survey, eco);
        assertTrue(offVein.atHome(scarcity.itemHomes("minecraft:diamond")), "the biome is a diamond home");
        assertFalse(offVein.makes("minecraft:diamond", scarcity), "but without the vein there are no diamonds to sell");
    }

    @Test
    void whatLandMakesFollowsThePreset() throws Exception {
        Scarcity s = ScarcityTest.scarcity();
        assertTrue(s.isOre("minecraft:raw_iron") && s.isOre("minecraft:coal"));
        assertFalse(s.isOre("minecraft:oak_log"));
        assertEquals(s.breedHomes("minecraft:cow"), s.makeHomes("minecraft:leather"), "leather comes from where cows breed");
        assertEquals(s.itemHomes("minecraft:melon"), s.makeHomes("minecraft:melon"));
        assertTrue(s.isOre("minecraft:emerald") && Scarcity.openLoot("minecraft:emerald"),
                "emerald comes with the redstone vein for tributes, but drops and trades stay open");
        assertEquals("redstone", s.veinOf("minecraft:emerald", List.of("redstone")));
        for (Map.Entry<String, List<String>> e : Scarcity.PRODUCED_BY.entrySet()) {
            for (String animal : e.getValue()) assertNotNull(s.breedHomes(animal), animal + " should have breeding homes");
        }
        assertTrue(s.makeHomes("minecraft:mutton").contains("minecraft:stony_peaks"), "goats and sheep make mutton in stony peaks");

        // A desert start makes cactus and sand; it has no wheat-fed sheep, no spruce and no melons.
        Economy eco = ClaimSurveyTest.economy();
        ContinentPlan plan = ContinentPlan.create(7, ClaimSurveyTest.world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        Region desert = plan.regions().stream().filter(x -> x.biome().equals("minecraft:desert")).findFirst().orElseThrow();
        CellPos c = survey.layout().grid().cellOfBlock((int) desert.x(), (int) desert.z());
        Holdings h = Holdings.of(new HashSet<>(List.of(c)), survey, eco);
        assertTrue(h.makes("minecraft:cactus", s) && h.makes("minecraft:sand", s), h.biomes().toString());
        assertFalse(h.makes("minecraft:spruce_log", s) || h.makes("minecraft:melon", s) || h.makes("minecraft:white_wool", s));
        assertTrue(h.makes("minecraft:cod", s), "open goods are made everywhere");
        assertFalse(h.makes("minecraft:emerald", s), "emerald comes with the redstone vein, which never lands in the desert");
    }
}
