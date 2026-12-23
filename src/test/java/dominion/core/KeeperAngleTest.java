package dominion.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class KeeperAngleTest {
    @Test
    void facesTheSpawnDirectionEvenBeforeTheFirstTick() {
        KeeperAngle angle = new KeeperAngle();
        assertEquals(-135f, angle.sample(0.5f, -135));
        angle.tick(-135);
        assertEquals(-135f, angle.sample(0, 0));
        assertEquals(-135f, angle.sample(1, 0));
    }

    @Test
    void movesBetweenNotchesAndKeepsUpInBothDirections() {
        for (float notch : new float[] {360f / 256, -360f / 256}) {
            KeeperAngle angle = new KeeperAngle();
            angle.tick(0);
            float last = 0;
            for (int tick = 1; tick <= 40; tick++) {
                float target = ((tick + 1) / 2) * notch;
                angle.tick(target);
                float next = angle.sample(1, target);
                assertEquals(last, angle.sample(0, target));
                assertTrue((next - last) * notch > 0);
                assertTrue(Math.abs(target - next) < Math.abs(notch));
                last = next;
            }
        }
    }

    @Test
    void framesDoNotAdvanceTheTurnAndPitchComesToRest() {
        KeeperAngle pitch = new KeeperAngle();
        pitch.tick(0);
        pitch.tick(-60);
        assertEquals(-30f, pitch.sample(1, -60));
        assertEquals(-15f, pitch.sample(0.5f, -60));
        pitch.tick(-60);
        assertEquals(-45f, pitch.sample(1, -60));
        for (int i = 0; i < 16; i++) pitch.tick(-60);
        assertEquals(-60f, pitch.sample(0, -60));
    }

    @Test
    void crossesTheSeamByTheShortArcEvenBetweenFrames() {
        for (int sign : new int[] {-1, 1}) {
            KeeperAngle yaw = new KeeperAngle();
            yaw.tick(sign * 179);
            yaw.tick(sign * -179);
            assertEquals(sign * -180.5f, yaw.sample(0.5f, 0));
            assertEquals(sign * -180f, yaw.sample(1, 0));
        }
    }
}
