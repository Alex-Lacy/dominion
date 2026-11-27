package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimLayout;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.ClaimPricing;
import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.PriceConfig;
import io.github.alexlacy.dominion.core.TributePicker;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Claims on real planned worlds: cell size, fair share, room for every player to found, and the price items. */
class ClaimSurveyTest {
    static Economy economy() throws Exception {
        return Economy.parse(Files.readString(Path.of("src/main/resources/data/dominion/economy/economy.txt")));
    }

    static PlannerConfig world(int players, double size) {
        return PlannerConfig.forPlayers(players, size, 0.55, 1, 1, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    @Test
    void everyGroupSizeGetsAboutAHundredCellsEach() {
        for (int players : new int[] {1, 2, 4, 8, 16}) {
            for (double size : new double[] {0.5, 1, 2}) {
                ClaimLayout l = ClaimSurvey.create(ContinentPlan.create(7, world(players, size)), players).layout();
                System.out.printf("%2d players, size %.1f: cells %d x %d chunks, %d claimable, fair share %.0f, founding gap %d cells%n",
                        players, size, l.cellChunks(), l.cellChunks(), l.claimableCells(), l.fairShare(), l.foundingGapCells());
                assertTrue(l.fairShare() >= 50 && l.fairShare() <= 200, players + " players, size " + size + ": fair share " + l.fairShare());
            }
        }
    }

    @Test
    void everyPlayerHasRoomToFound() {
        for (int players : new int[] {1, 4, 6, 16}) {
            ContinentPlan plan = ContinentPlan.create(11, world(players, 1));
            ClaimSurvey survey = ClaimSurvey.create(plan, players);
            ClaimMap map = new ClaimMap();
            int founded = 0;
            // Found greedily, scanning the map row by row: a poor packing, so real players have more room.
            int r = (int) (plan.borderSide() / 2 / survey.layout().cellBlocks());
            for (int cz = -r; cz <= r; cz++) {
                for (int cx = -r; cx <= r; cx++) {
                    CellPos c = new CellPos(cx, cz);
                    if (!survey.cell(c).claimable() || survey.cell(c).landShare() < 0.9) continue;
                    if (map.found(UUID.randomUUID(), c, survey.layout().foundingGapCells()) == ClaimMap.Result.OK) founded++;
                }
            }
            System.out.println(players + " players: " + founded + " founding spots");
            assertTrue(founded >= players + Math.max(2, players / 4), players + " players: only " + founded + " founding spots");
        }
    }

    @Test
    void claimPricesFollowTheAudit() throws Exception {
        Economy eco = economy();
        ContinentPlan plan = ContinentPlan.create(3, world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        ClaimPricing pricing = new ClaimPricing(PriceConfig.defaults());
        ClaimQuote quotes = new ClaimQuote(survey, eco, pricing, 3);
        assertTrue(quotes.p0() > 3 && quotes.p0() < 6, "P0 " + quotes.p0());

        Region home = plan.regions().stream().filter(r -> r.biome().equals("minecraft:jungle")).findFirst().orElseThrow();
        CellPos centre = survey.layout().grid().cellOfBlock((int) home.x(), (int) home.z());
        UUID me = UUID.randomUUID();
        ClaimMap map = new ClaimMap();
        assertEquals(ClaimMap.Result.OK, map.found(me, centre, survey.layout().foundingGapCells()));

        List<String> ladder = new ArrayList<>();
        double last = 0;
        CellPos next = new CellPos(centre.x() + 2, centre.z());
        for (int k = 1; k <= 6; k++) {
            ClaimQuote.Quote q = quotes.quote(map, me, next);
            assertTrue(q.ok(), "claim " + k + ": " + q.check());
            assertEquals(q, quotes.quote(map, me, next), "a quote can't be rerolled");
            for (TributePicker.Slot s : q.slots()) {
                assertTrue(s.qty() >= 1 && s.vpPaid() <= 1.5 * s.vpAsked() + 0.5, s.toString());
            }
            assertEquals(k >= 3, q.slots().stream().anyMatch(TributePicker.Slot::foreign), "foreign goods from claim 3: " + q);
            ladder.add(String.format("%d: %.1f VP %s", k, q.vp(), q.slots().stream().map(s -> s.qty() + " " + s.item().replace("minecraft:", "")).toList()));
            if (!q.infill()) {
                assertTrue(q.vp() / q.cellValue() > last, "prices rise");
                last = q.vp() / q.cellValue();
            }
            map.claim(me, next);
            next = new CellPos(next.x() + 1, next.z());
        }
        ladder.forEach(System.out::println);

        // The claimPriceScale setting scales the price, and the items with it.
        ClaimQuote.Quote base = quotes.quote(map, me, next);
        quotes.setScale(() -> 2.0);
        ClaimQuote.Quote doubled = quotes.quote(map, me, next);
        assertEquals(2 * base.vp(), doubled.vp(), 1e-9);
        // The picker may switch to dearer goods, so compare what the items are worth, not how many there are.
        double before = base.slots().stream().mapToDouble(TributePicker.Slot::vpPaid).sum(), after = doubled.slots().stream().mapToDouble(TributePicker.Slot::vpPaid).sum();
        assertTrue(after > 1.7 * before, "items worth " + before + " -> " + after);
    }

    @Test
    void outpostCostsAboutNineClaimsInHomeGoods() throws Exception {
        Economy eco = economy();
        ContinentPlan plan = ContinentPlan.create(3, world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        ClaimQuote quotes = new ClaimQuote(survey, eco, new ClaimPricing(PriceConfig.defaults()), 3);
        int gap = survey.layout().foundingGapCells();
        Region home = plan.regions().stream().filter(r -> r.biome().equals("minecraft:jungle")).findFirst().orElseThrow();
        CellPos centre = survey.layout().grid().cellOfBlock((int) home.x(), (int) home.z());
        UUID me = UUID.randomUUID();
        ClaimMap map = new ClaimMap();
        map.found(me, centre, gap);
        // Somewhere claimable well away from home.
        CellPos far = null;
        for (int d = gap + 3; d < 40 && far == null; d++) {
            for (CellPos c : List.of(new CellPos(centre.x() + d, centre.z()), new CellPos(centre.x() - d, centre.z()),
                    new CellPos(centre.x(), centre.z() + d), new CellPos(centre.x(), centre.z() - d))) {
                if (far == null && survey.cell(c).claimable() && survey.cell(c).landShare() > 0.5) far = c;
            }
        }
        assertTrue(far != null, "no claimable land away from home");
        ClaimQuote.Quote outpost = quotes.outpost(map, me, far, gap);
        assertTrue(outpost.ok(), outpost.check().toString());
        ClaimQuote.Quote one = quotes.quote(map, me, new CellPos(centre.x() + 2, centre.z()));
        double ratio = outpost.vp() / one.vp();
        assertTrue(ratio > 6 && ratio < 20, "an outpost costs " + ratio + " times one claim");
        // Paid in goods from the biomes the player owns now, not from where the outpost goes.
        var owned = quotes.ownedMix(map, me).keySet();
        var local = outpost.slots().stream().filter(sl -> !sl.foreign()).toList();
        assertTrue(!local.isEmpty());
        for (var sl : local) assertTrue(owned.contains(sl.biome()), sl + " is not from " + owned);
        assertEquals(outpost, quotes.outpost(map, me, far, gap), "an outpost price can't be rerolled");
        System.out.printf("outpost: %.1f VP (%.1f x one claim): %s%n", outpost.vp(), ratio,
                outpost.slots().stream().map(sl -> sl.qty() + " " + sl.item().replace("minecraft:", "")).toList());
    }

    @Test
    void oceanFarFromLandCantBeClaimed() {
        ContinentPlan plan = ContinentPlan.create(5, world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        int edge = (int) (plan.borderSide() / 2) - 8;
        CellPos corner = survey.layout().grid().cellOfBlock(edge, edge);
        assertTrue(!survey.cell(corner).claimable(), "far ocean at the border corner");
        assertNotEquals(0, survey.layout().foundingGapCells());
    }
}
