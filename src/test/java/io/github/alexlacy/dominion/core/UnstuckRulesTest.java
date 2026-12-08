package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** /unstuck timing: cracks after its first quarter, ticks land on each stage, cooldown and countdown text. */
class UnstuckRulesTest {
    @Test
    void cracksAfterTheFirstQuarter() {
        int life = 300 * 20; // 6000: whole to 1500, then a stage every 1500
        assertEquals(0, UnstuckRules.crackStage(0, life));
        assertEquals(0, UnstuckRules.crackStage(1499, life));
        assertEquals(1, UnstuckRules.crackStage(1500, life));
        assertEquals(2, UnstuckRules.crackStage(3000, life));
        assertEquals(3, UnstuckRules.crackStage(4500, life));
        assertEquals(3, UnstuckRules.crackStage(life - 1, life));
    }

    @Test
    void scheduledTicksVisitEveryStageAndTheEnd() {
        int life = 300 * 20;
        long age = 0;
        int lastStage = 0, ticks = 0;
        while (age < life && ticks++ < 20) {
            age += UnstuckRules.nextTick(age, life);
            int st = UnstuckRules.crackStage(age, life);
            assertTrue(st >= lastStage);
            lastStage = st;
        }
        assertEquals(life, age, "the last tick lands when the block is due");
        assertTrue(ticks <= 5, "took " + ticks + " ticks");
        // A short life still stays whole for its first quarter.
        assertEquals(0, UnstuckRules.crackStage(0, 600));
        assertEquals(1, UnstuckRules.crackStage(150, 600));
    }

    @Test
    void cooldownAndText() {
        assertEquals(0, UnstuckRules.cooldownLeft(0, 1_000_000, 120));
        assertEquals(120 * 60_000L - 1000, UnstuckRules.cooldownLeft(1_000_000, 1_001_000, 120));
        assertEquals(0, UnstuckRules.cooldownLeft(1_000_000, 1_000_000 + 120 * 60_000L, 120));
        assertEquals("1h 59m", UnstuckRules.hoursMinutes(119 * 60_000L - 30_000));
        assertEquals("2h 00m", UnstuckRules.hoursMinutes(120 * 60_000L));
        assertEquals("12m", UnstuckRules.hoursMinutes(12 * 60_000L));
        assertEquals("45s", UnstuckRules.hoursMinutes(45_000));
        assertEquals("5:00", UnstuckRules.minutesSeconds(6000));
        assertEquals("0:01", UnstuckRules.minutesSeconds(1));
    }
}
