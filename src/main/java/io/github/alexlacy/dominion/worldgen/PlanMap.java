package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.MapRenderer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the plan's map (biomes, oceans, vein spots in black; north up) into the world folder. */
public final class PlanMap {
    private PlanMap() {}

    /** About 1,000 pixels across whatever the world size. */
    public static int blocksPerPixel(ContinentPlan plan) {
        return Math.max(1, (int) Math.ceil(plan.borderSide() / 1000.0));
    }

    public static void write(ContinentPlan plan, Path file) throws Exception {
        MapRenderer.write(plan, blocksPerPixel(plan), file.toFile());
    }

    public static void writeInBackground(ContinentPlan plan, Path file) {
        if (Files.exists(file)) {
            return;
        }
        Thread t = new Thread(() -> {
            try {
                write(plan, file);
                Dominion.LOGGER.info("Dominion map written to {} ({} blocks per pixel, north up)", file, blocksPerPixel(plan));
            } catch (Exception e) {
                Dominion.LOGGER.warn("Could not write Dominion map", e);
            }
        }, "Dominion map");
        t.setDaemon(true);
        t.start();
    }
}
