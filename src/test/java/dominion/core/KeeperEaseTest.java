package dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KeeperEaseTest {
    /** One step of a heading as it is sent. */
    private static final float NOTCH = 360.0f / 256.0f;

    /** The turn from a to b the short way round. */
    private static double turn(float a, float b) {
        return Math.IEEEremainder((double) b - a, 360.0);
    }

    @Test
    void mostOfATurnIsMadeInTwoTicks() {
        float one = KeeperEase.ease(0, 10), two = KeeperEase.ease(one, 10);
        assertEquals(5, one, 1e-4);
        assertEquals(7.5, two, 1e-4);
    }

    @Test
    void comesToRestExactlyOnItsMark() {
        float drawn = -60;
        for (int i = 0; i < 20; i++) drawn = KeeperEase.ease(drawn, 60);
        assertEquals(60, drawn, 0.0f);
        assertEquals(60, KeeperEase.ease(drawn, 60), 0.0f);
    }

    @Test
    void aSlowTurnMovesEveryTickInsteadOfHoldingAndJumping() {
        for (int sign = -1; sign <= 1; sign += 2) {
            float drawn = 0;
            for (int tick = 1; tick <= 400; tick++) {
                // A notch every third tick, about half a degree a tick, right round the circle.
                float next = KeeperEase.ease(drawn, sign * NOTCH * (tick / 3));
                double moved = sign * turn(drawn, next);
                if (tick >= 3) assertTrue(moved > 0.05 && moved < 0.9, "moved " + moved + " on tick " + tick);
                drawn = next;
            }
        }
    }

    @Test
    void keepsUpWithItsFastestTurn() {
        float drawn = 0, sent = 0;
        for (int tick = 0; tick < 200; tick++) {
            sent += 6;
            drawn = KeeperEase.ease(drawn, sent);
            assertTrue(Math.abs(turn(drawn, sent)) <= 6.01, "no more than a tick behind");
        }
    }

    @Test
    void turnsTheShortWayAcrossTheSeam() {
        assertEquals(10, turn(170, KeeperEase.ease(170, -170)), 1e-3);
        assertEquals(-10, turn(-170, KeeperEase.ease(-170, 170)), 1e-3);
        assertEquals(2, turn(359, KeeperEase.ease(359, 3)), 1e-3);
        assertEquals(1, turn(-719, KeeperEase.ease(-719, 3)), 1e-3, "whole turns apart");
    }

    @Test
    void anAboutTurnFinishesTheWayItStarted() {
        float drawn = 0;
        double turned = 0;
        for (int i = 0; i < 20; i++) {
            float next = KeeperEase.ease(drawn, 180);
            turned += turn(drawn, next);
            drawn = next;
        }
        assertEquals(180, Math.abs(turned), 1e-3);
    }
}
