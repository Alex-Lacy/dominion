package io.github.alexlacy.dominion.planner;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Renders a plan as a PNG: one pixel per {@code blocksPerPixel} blocks, coloured by biome, vein sites in black. */
public final class MapRenderer {
    private MapRenderer() {}

    public static BufferedImage render(ContinentPlan plan, int blocksPerPixel) {
        int half = (int) Math.ceil(plan.borderSide() / 2);
        int size = 2 * half / blocksPerPixel;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        for (int px = 0; px < size; px++) {
            for (int pz = 0; pz < size; pz++) {
                double x = -half + px * blocksPerPixel, z = -half + pz * blocksPerPixel;
                img.setRGB(px, pz, colour(plan.biomeAt(x, z)));
            }
        }
        plan.veinChunks().values().forEach(set -> set.forEach(c -> {
            int px = (ContinentPlan.unpackX(c) * 16 + half) / blocksPerPixel;
            int pz = (ContinentPlan.unpackZ(c) * 16 + half) / blocksPerPixel;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = px + dx, z = pz + dz;
                    if (x >= 0 && z >= 0 && x < size && z < size) {
                        img.setRGB(x, z, 0x000000);
                    }
                }
            }
        }));
        return img;
    }

    public static void write(ContinentPlan plan, int blocksPerPixel, File out) throws IOException {
        ImageIO.write(render(plan, blocksPerPixel), "png", out);
    }

    /** A stable colour per biome: oceans blue, everything else hashed. */
    public static int colour(String biome) {
        if (biome.contains("ocean")) {
            return biome.contains("deep") ? 0x1A3A7A : 0x2F5FB0;
        }
        int h = biome.hashCode();
        int r = 80 + (h & 0x7F), g = 80 + ((h >> 8) & 0x7F), b = 40 + ((h >> 16) & 0x5F);
        if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice") || biome.contains("peaks")) {
            return 0xE0E8F0 - (h & 0x1F1F1F);
        }
        if (biome.contains("desert") || biome.contains("badlands") || biome.contains("savanna")) {
            return 0xD0A050 + (h & 0x1F1F00);
        }
        return (r << 16) | (g << 8) | b;
    }
}
