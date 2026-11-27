package io.github.alexlacy.dominion.worldgen;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.Region;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /dominion where | regions | tp <biome> | vein <ore> [n] | map. For operators, to look around a
 * Dominion world without exploring all of it.
 */
public final class DominionCommands {
    private DominionCommands() {}

    public static void register(RegisterCommandsEvent event) {
        build(event.getDispatcher());
    }

    static void build(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("dominion")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("where").executes(DominionCommands::where))
                .then(Commands.literal("regions").executes(DominionCommands::regions))
                .then(Commands.literal("map").executes(DominionCommands::map))
                .then(Commands.literal("tp").then(Commands.argument("biome", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(biomeNames(), b))
                        .executes(DominionCommands::tpBiome)))
                .then(Commands.literal("vein").then(Commands.argument("ore", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(plan() == null ? List.of() : plan().veinChunks().keySet(), b))
                        .executes(c -> tpVein(c, 1))
                        .then(Commands.argument("number", IntegerArgumentType.integer(1))
                                .executes(c -> tpVein(c, IntegerArgumentType.getInteger(c, "number")))))));
    }

    private static ContinentPlan plan() {
        return ActivePlan.get();
    }

    private static boolean needPlan(CommandSourceStack s) {
        if (plan() == null) {
            s.sendFailure(Component.literal("This isn't a Dominion world."));
            return false;
        }
        return true;
    }

    private static List<String> biomeNames() {
        ContinentPlan plan = plan();
        List<String> out = new ArrayList<>();
        if (plan != null) {
            plan.regions().forEach(r -> out.add(shortName(r.biome())));
            plan.islands().forEach(r -> out.add(shortName(r.biome())));
        }
        return out;
    }

    static String shortName(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    /** The region for a biome name, with or without "minecraft:", or null. */
    public static Region findRegion(ContinentPlan plan, String name) {
        String id = name.contains(":") ? name : "minecraft:" + name;
        for (Region r : plan.regions()) if (r.biome().equals(id)) return r;
        for (Region r : plan.islands()) if (r.biome().equals(id)) return r;
        return null;
    }

    /** Chunk of the n-th (from 1) vein of an ore, nearest the continent centre first, or null. */
    public static long[] veinChunk(ContinentPlan plan, String ore, int n) {
        var set = plan.veinChunks().get(ore.toLowerCase(Locale.ROOT));
        if (set == null || n > set.size()) return null;
        List<Long> sorted = new ArrayList<>(set);
        sorted.sort((a, b) -> Long.compare(dist2(a), dist2(b)));
        long c = sorted.get(n - 1);
        return new long[] {ContinentPlan.unpackX(c), ContinentPlan.unpackZ(c), set.size()};
    }

    private static long dist2(long c) {
        long x = ContinentPlan.unpackX(c), z = ContinentPlan.unpackZ(c);
        return x * x + z * z;
    }

    private static int where(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        if (!needPlan(s)) return 0;
        ContinentPlan plan = plan();
        Vec3 p = s.getPosition();
        Region r = plan.regionAt(p.x, p.z);
        boolean land = plan.landness(p.x, p.z) > 0;
        String msg = land
                ? String.format("Region %s (%s band), centre %d %d.", shortName(r.biome()), r.band(), (int) r.x(), (int) r.z())
                : String.format("Ocean (%s). Nearest region: %s.", shortName(plan.biomeAt(p.x, p.z)), shortName(r.biome()));
        s.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int regions(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        if (!needPlan(s)) return 0;
        ContinentPlan plan = plan();
        StringBuilder b = new StringBuilder("Regions, north to south:");
        List<Region> all = new ArrayList<>(plan.regions());
        all.addAll(plan.islands());
        all.sort((a, x) -> Double.compare(a.z(), x.z()));
        for (Region r : all) b.append(String.format("%n  %s at %d %d (%s)", shortName(r.biome()), (int) r.x(), (int) r.z(), r.band()));
        s.sendSuccess(() -> Component.literal(b.toString()), false);
        return all.size();
    }

    private static int map(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        if (!needPlan(s)) return 0;
        Path file = s.getServer().getWorldPath(LevelResource.ROOT).resolve("dominion-map.png");
        try {
            PlanMap.write(plan(), file);
        } catch (Exception e) {
            s.sendFailure(Component.literal("Could not write the map: " + e));
            return 0;
        }
        s.sendSuccess(() -> Component.literal("Map written to " + file.toAbsolutePath().normalize()
                + " (" + PlanMap.blocksPerPixel(plan()) + " blocks per pixel, north up, black dots are ore veins)."), false);
        return 1;
    }

    private static int tpBiome(CommandContext<CommandSourceStack> c) {
        CommandSourceStack s = c.getSource();
        if (!needPlan(s)) return 0;
        String name = StringArgumentType.getString(c, "biome").trim();
        Region r = findRegion(plan(), name);
        if (r == null) {
            s.sendFailure(Component.literal("No " + name + " region in this world. Try /dominion regions."));
            return 0;
        }
        teleport(s, (int) r.x(), (int) r.z(), null);
        s.sendSuccess(() -> Component.literal("Teleported to the centre of " + shortName(r.biome()) + "."), false);
        return 1;
    }

    private static int tpVein(CommandContext<CommandSourceStack> c, int n) {
        CommandSourceStack s = c.getSource();
        if (!needPlan(s)) return 0;
        String ore = StringArgumentType.getString(c, "ore");
        long[] v = veinChunk(plan(), ore, n);
        if (v == null) {
            s.sendFailure(Component.literal("No " + ore + " vein number " + n + ". Ores: " + plan().veinChunks().keySet()));
            return 0;
        }
        int x = (int) v[0] * 16 + 8, z = (int) v[1] * 16 + 8;
        var spec = OreVeinStructure.spec(plan(), ore);
        int y = OreVeinStructure.shapeIn(s.getServer().overworld(), plan(), spec.name(), (int) v[0], (int) v[1]).y();
        teleport(s, x, z, null);
        s.sendSuccess(() -> Component.literal(String.format("Above %s vein %d of %d. Its centre is at %d %d %d, radius about %d blocks.",
                ore, n, v[2], x, y, z, spec.radius())), false);
        return 1;
    }

    private static void teleport(CommandSourceStack s, int x, int z, Integer y) {
        ServerLevel level = s.getServer().overworld();
        level.getChunk(x >> 4, z >> 4);
        int top = y != null ? y : level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
        s.getServer().getCommands().performPrefixedCommand(s, "execute in minecraft:overworld run tp @s " + x + " " + top + " " + z);
    }
}
