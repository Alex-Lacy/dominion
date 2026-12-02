package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
            if (q.shape() != io.github.alexlacy.dominion.core.ClaimMap.Shape.INFILL) {
                assertTrue(q.vp() / q.cellValue() > last, "prices rise");
                last = q.vp() / q.cellValue();
            }
            assertEquals(k == 1 ? io.github.alexlacy.dominion.core.ClaimMap.Shape.PLAIN : io.github.alexlacy.dominion.core.ClaimMap.Shape.FINGER,
                    q.shape(), "a straight one-cell spur is a finger from its second cell");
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
    void oceanFarFromLandDoesntCountTowardTheLayout() {
        ContinentPlan plan = ContinentPlan.create(5, world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        int edge = (int) (plan.borderSide() / 2) - 8;
        CellPos corner = survey.layout().grid().cellOfBlock(edge, edge);
        assertTrue(!survey.cell(corner).claimable(), "far ocean at the border corner");
        assertNotEquals(0, survey.layout().foundingGapCells());
    }

    /** Cell numbers come from clients too (a map pan, a pay request): any of them must answer, as unclaimable sea. */
    @Test
    void cellsFarOutsideTheWorldAreOpenSea() {
        ContinentPlan plan = ContinentPlan.create(7, world(4, 1));
        ClaimSurvey survey = ClaimSurvey.create(plan, 4);
        for (CellPos far : new CellPos[] {new CellPos(1_000_000, 0), new CellPos(0, -1_000_000),
                new CellPos(Integer.MAX_VALUE, Integer.MIN_VALUE), new CellPos(Integer.MIN_VALUE, Integer.MAX_VALUE)}) {
            ClaimSurvey.CellInfo info = survey.cell(far);
            assertFalse(info.claimable(), far + " is claimable");
            assertEquals(0.0, info.landShare(), far + " has land");
            assertEquals("minecraft:ocean", info.mainBiome());
        }
        // A cell just past the border measures the same as it always did.
        int r = (int) (plan.borderSide() / 2 / survey.layout().cellBlocks()) + 3;
        assertFalse(survey.cell(new CellPos(r, 0)).claimable());
        assertTrue(survey.cell(new CellPos(0, 0)).claimable());
    }
}
