package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.planner.OreHomes;
import io.github.alexlacy.dominion.planner.PlannerConfig;
import io.github.alexlacy.dominion.planner.RegionSpec;
import io.github.alexlacy.dominion.worldgen.DominionBiomeSource;
import io.github.alexlacy.dominion.worldgen.WorldgenConfig;
import java.util.function.DoubleFunction;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** The "Customize" screen for the Dominion world type: players, world size, land, ore amount, vein size, ore homes, ores. */
public final class DominionWorldScreen extends Screen {
    private final CreateWorldScreen parent;
    private final DominionBiomeSource source;
    private int players;
    private double worldSize, landFraction, oreAmount, veinSize, veinCount, veinShape;
    private OreHomes oreHomes;
    /** Ores switched off on the "Ores..." screen. */
    private final java.util.Set<String> oresOff = new java.util.LinkedHashSet<>();
    private final boolean tin = io.github.alexlacy.dominion.worldgen.TinOre.present();
    private StringWidget summary;

    public DominionWorldScreen(CreateWorldScreen parent, WorldCreationContext context) {
        super(Component.literal("Dominion world settings"));
        this.parent = parent;
        ChunkGenerator gen = context.selectedDimensions().overworld();
        this.source = gen.getBiomeSource() instanceof DominionBiomeSource s ? s : null;
        DominionBiomeSource.Settings st = source != null ? source.settings() : DominionBiomeSource.Settings.empty();
        WorldgenConfig.Inputs in = WorldgenConfig.inputs();
        players = st.players().orElse(in.players());
        worldSize = st.worldSize().orElse(in.worldSize());
        landFraction = st.landFraction().orElse(in.landFraction());
        oreAmount = st.oreAmount().orElse(in.oreAmount());
        veinSize = st.veinSize().orElse(in.veinSize());
        veinCount = st.veinCount().orElse(in.veinCount());
        veinShape = st.veinShape().orElse(in.veinShape());
        oreHomes = st.oreHomes().map(OreHomes::parse).orElse(in.oreHomes());
        oresOff.addAll(st.oresOff().orElse(java.util.List.of()));
    }

    @Override
    protected void init() {
        int x = width / 2 - 155, w = 310, y = 28;
        // Rows close up on a short window so the summary always clears the buttons.
        int by = height - 28, step = Math.max(21, Math.min(24, (by - 16 - y) / 8));
        addRenderableWidget(new StringWidget(x, 12, w, 12, title, font));
        addRenderableWidget(slider(x, y, w, "Players", 1, 64, 1, v -> players, v -> players = (int) Math.round(v), v -> String.valueOf((int) Math.round(v))));
        y += step;
        addRenderableWidget(slider(x, y, w, "World size", 0.5, 2.0, 0.05, v -> worldSize, v -> worldSize = v, v -> pct(v)));
        y += step;
        addRenderableWidget(slider(x, y, w, "Land vs ocean", 0.3, 0.8, 0.01, v -> landFraction, v -> landFraction = v, v -> pct(v) + " of the map is land"));
        y += step;
        addRenderableWidget(slider(x, y, w, "Total ore", 0.25, 4.0, 0.05, v -> oreAmount, v -> oreAmount = v, v -> pct(v)));
        y += step;
        addRenderableWidget(slider(x, y, w, "Vein spread", 0.5, 2.0, 0.05, v -> veinSize, v -> veinSize = v,
                v -> pct(v) + (v < 0.95 ? " (packed tighter)" : v > 1.05 ? " (spread thinner)" : "")));
        y += step;
        addRenderableWidget(slider(x, y, w, "Number of veins", 0.25, 2.0, 0.05, v -> veinCount, v -> veinCount = v,
                v -> pct(v) + (v < 0.95 ? " (fewer, richer)" : v > 1.05 ? " (more, poorer)" : "")));
        y += step;
        addRenderableWidget(slider(x, y, w, "Vein shape", 0.0, 1.0, 0.1, v -> veinShape, v -> veinShape = v,
                v -> (v > 0.66 ? "upright (quarries)" : v < 0.34 ? "flat seams (tunnels)" : "in between") + ", " + pct(v) + " upright"));
        y += step;
        addRenderableWidget(Button.builder(oreHomesLabel(), b -> {
            oreHomes = oreHomes.next();
            b.setMessage(oreHomesLabel());
        }).bounds(x, y, w - 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Ores..."), b -> minecraft.gui.setScreen(new OresScreen(this, oresOff, tin)))
                .bounds(x + w - 86, y, 86, 20).build());
        y = Math.min(y + step + 6, by - 14);
        summary = addRenderableWidget(new StringWidget(x, y, w, 12, Component.empty(), font));
        updateSummary();
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> apply()).bounds(width / 2 - 155, by, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(width / 2 + 5, by, 150, 20).build());
    }

    private Component oreHomesLabel() {
        return Component.literal("Ore homes: " + oreHomes.label() + switch (oreHomes) {
            case RANDOM, RANDOM_V1 -> " (new biomes every world)";
            case LISTED, LISTED_V1 -> " (spread over each ore's list)";
            case FIXED -> " (same biomes every world)";
        });
    }

    private static double round(double v, double step) {
        return Math.round(v / step) * step;
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private void updateSummary() {
        if (summary == null) return;
        var ores = io.github.alexlacy.dominion.planner.OreChoice.select(WorldgenConfig.inputs().baseVeins(), tin, oresOff);
        PlannerConfig c = new WorldgenConfig.Inputs(players, worldSize, landFraction, oreAmount, veinSize, veinCount, veinShape, 0,
                WorldgenConfig.inputs().regions(), ores, oreHomes).toPlanner();
        long land = c.regions().stream().filter(r -> r.kind() == RegionSpec.Kind.LAND).count();
        long across = Math.round(2 * Math.sqrt(land * (double) c.regionSizeBlocks() * c.regionSizeBlocks() / Math.PI));
        int veins = c.veins().stream().mapToInt(io.github.alexlacy.dominion.planner.VeinSpec::count).sum();
        int diamonds = c.veins().stream().filter(v -> v.name().equals("diamond")).mapToInt(io.github.alexlacy.dominion.planner.VeinSpec::count).sum();
        summary.setMessage(Component.literal("Land about " + across + " blocks across, " + veins + " ore veins ("
                + (oresOff.contains("diamond") ? "no diamond" : diamonds + " diamond") + (oresOff.isEmpty() ? "" : ", " + oresOff.size() + " ores off") + ")"));
    }

    /** A slider that snaps to whole steps of the setting, so the handle only rests on values it can take. */
    private AbstractSliderButton slider(int x, int y, int w, String label, double min, double max, double step,
                                        ToDoubleFunction<Void> get, java.util.function.DoubleConsumer set, DoubleFunction<String> text) {
        double start = (get.applyAsDouble(null) - min) / (max - min);
        return new AbstractSliderButton(x, y, w, 20, Component.empty(), Math.max(0, Math.min(1, start))) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(label + ": " + text.apply(min + value * (max - min))));
            }

            @Override
            protected void applyValue() {
                double real = Math.max(min, Math.min(max, Math.round((min + round(value * (max - min), step)) * 1e6) / 1e6));
                value = (real - min) / (max - min);
                set.accept(real);
                updateSummary();
            }
        };
    }

    private void apply() {
        DominionBiomeSource.Settings settings = DominionBiomeSource.Settings.of(players, worldSize, landFraction, oreAmount, veinSize, veinCount, veinShape, oreHomes,
                java.util.List.copyOf(oresOff));
        parent.getUiState().updateDimensions((access, dims) -> {
            if (dims.overworld() instanceof NoiseBasedChunkGenerator noise && noise.getBiomeSource() instanceof DominionBiomeSource src) {
                return dims.replaceOverworldGenerator(access, new NoiseBasedChunkGenerator(src.withSettings(settings), noise.generatorSettings()));
            }
            return dims;
        });
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
