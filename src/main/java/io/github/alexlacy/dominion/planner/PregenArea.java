package io.github.alexlacy.dominion.planner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The chunks worth generating ahead of play: every chunk with land in it, plus a margin of sea around the
 * coast (so boats and the view from the beach don't hit fresh chunks), nearest the centre first.
 */
public final class PregenArea {
    private PregenArea() {}

    /** Chunk positions as {x, z} pairs, packed into one array: x0, z0, x1, z1, ... sorted by distance from 0, 0. */
    public static int[] chunks(ContinentPlan plan, int marginChunks) {
        int reach = (int) Math.ceil(plan.continentRadius() * 1.4 / 16) + marginChunks + 1;
        int size = 2 * reach + 1;
        boolean[] land = new boolean[size * size];
        for (int cx = -reach; cx <= reach; cx++) {
            for (int cz = -reach; cz <= reach; cz++) {
                // Four samples per chunk, so a thin spit of land isn't missed.
                double x = cx * 16, z = cz * 16;
                land[(cx + reach) * size + (cz + reach)] = plan.landness(x + 4, z + 4) > 0 || plan.landness(x + 12, z + 4) > 0
                        || plan.landness(x + 4, z + 12) > 0 || plan.landness(x + 12, z + 12) > 0;
            }
        }
        // Dilate the land by the margin (a disc of chunks).
        boolean[] keep = new boolean[size * size];
        int m2 = marginChunks * marginChunks;
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                if (!land[i * size + j]) continue;
                for (int di = -marginChunks; di <= marginChunks; di++) {
                    for (int dj = -marginChunks; dj <= marginChunks; dj++) {
                        if (di * di + dj * dj > m2) continue;
                        int a = i + di, b = j + dj;
                        if (a >= 0 && b >= 0 && a < size && b < size) keep[a * size + b] = true;
                    }
                }
            }
        }
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                if (keep[i * size + j]) out.add(new int[] {i - reach, j - reach});
            }
        }
        out.sort((p, q) -> Long.compare((long) p[0] * p[0] + (long) p[1] * p[1], (long) q[0] * q[0] + (long) q[1] * q[1]));
        int[] flat = new int[out.size() * 2];
        for (int k = 0; k < out.size(); k++) {
            flat[2 * k] = out.get(k)[0];
            flat[2 * k + 1] = out.get(k)[1];
        }
        return flat;
    }

    /** Whether the packed list holds chunk cx, cz. */
    public static boolean contains(int[] chunks, int cx, int cz) {
        for (int k = 0; k < chunks.length; k += 2) {
            if (chunks[k] == cx && chunks[k + 1] == cz) return true;
        }
        return false;
    }

    static int count(int[] chunks) {
        return chunks.length / 2;
    }

    static int[] first(int[] chunks) {
        return Arrays.copyOf(chunks, 2);
    }
}
