package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class EconomyTest {
    static Economy load() throws Exception {
        return Economy.parse(Files.readString(Path.of("src/main/resources/data/dominion/economy/economy.txt")));
    }

    @Test
    void theAuditCopyParsesAndIsComplete() throws Exception {
        Economy e = load();
        assertTrue(e.problems().isEmpty(), e.problems().toString());
        assertEquals(38, e.biomes().values().stream().filter(Economy.Biome::claimable).count());
        assertEquals(0.08, e.vp("minecraft:jungle_log"), 1e-9);
        assertEquals(576, e.slots().crateSize());
    }

    @Test
    void claimLayoutMatchesTheAuditsReferenceWorld() {
        // Audit: region 768, 38 land regions, 6 players: 14 x 14 chunk cells, 607 cells, fair share about 101.
        ClaimLayout l = ClaimLayout.estimate(38, 768, 6);
        assertEquals(14, l.cellChunks());
        assertEquals(607, l.claimableCells());
        assertEquals(101.2, l.fairShare(), 0.1);
        assertEquals(4.589, new ClaimPricing(PriceConfig.defaults()).calibrateP0(l.fairShare()), 0.002);
    }

    @Test
    void layoutTextRoundTrips() {
        ClaimLayout l = new ClaimLayout(4, 464, 4, 4);
        assertEquals(l, ClaimLayout.parse(l.format()));
    }
}
