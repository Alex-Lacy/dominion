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
import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /dominion where | regions | siege reset | siege advance <minutes> | tp <biome> | vein <ore> [n] | map | pregen [stop|status] | lag | flyspeed <x> | strip <radius> | strip <ore> [n].
 * For operators (cheats on), to look around a Dominion world without exploring all of it. strip can't be undone.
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
                .then(Commands.literal("lag").executes(c -> {
                    var top = io.github.alexlacy.dominion.log.LagWatch.hotspots(c.getSource().getServer().overworld(), 5);
                    double mspt = c.getSource().getServer().getAverageTickTimeNanos() / 1e6;
                    return say(c, String.format("%.1f ms a tick (50 is the limit). Busiest chunks:%n", mspt)
                            + String.join("\n", top.stream().map(io.github.alexlacy.dominion.log.LagWatch.Hotspot::describe).toList()));
                }))
                .then(Commands.literal("pregen")
                        .executes(c -> say(c, Pregen.start(c.getSource().getServer(),
                                c.getSource().getEntity() == null ? null : c.getSource().getEntity().getUUID())))
                        .then(Commands.literal("stop").executes(c -> say(c, Pregen.stop(c.getSource().getServer()))))
                        .then(Commands.literal("status").executes(c -> say(c, Pregen.status()))))
                .then(Commands.literal("flyspeed").then(Commands.argument("multiplier", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0.1f, 20f))
                        .executes(c -> flySpeed(c, com.mojang.brigadier.arguments.FloatArgumentType.getFloat(c, "multiplier")))))
                .then(Commands.literal("nightvision").executes(DominionCommands::nightVision))
                // An admin moves a player's territory: back to wilderness and a new Founding Stone, while they own only the
                // founding cells. Not a player command: too easy to abuse, and the start map already shows where ore is.
                .then(Commands.literal("refound").then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                        .executes(c -> {
                            var p = net.minecraft.commands.arguments.EntityArgument.getPlayer(c, "player");
                            String why = io.github.alexlacy.dominion.claims.Claims.refound(p);
                            if (why != null) {
                                c.getSource().sendFailure(Component.literal(why));
                                return 0;
                            }
                            p.sendSystemMessage(Component.literal("An admin has moved your territory: your land is wilderness again and you have a new Founding Stone. "
                                    + "Use it where you'd rather live.").withStyle(net.minecraft.ChatFormatting.YELLOW));
                            return say(c, p.getName().getString() + "'s territory is wilderness again; they have a new Founding Stone.");
                        })))
                .then(Commands.literal("siege")
                        .then(Commands.literal("reset").executes(c -> say(c, "Cleared " + io.github.alexlacy.dominion.siege.Sieges.clearAllCooldowns(c.getSource().getServer())
                                + " siege cooldowns and shields. Anyone can besiege, or be besieged, now.")))
                        .then(Commands.literal("advance").then(Commands.argument("minutes", IntegerArgumentType.integer(1, 48 * 60))
                                .executes(c -> siegeAdvance(c, IntegerArgumentType.getInteger(c, "minutes"))))))
                .then(Commands.literal("light")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(4, MAX_STRIP_RADIUS))
                                .executes(c -> light(c, IntegerArgumentType.getInteger(c, "radius"), true)))
                        .then(Commands.literal("clear").then(Commands.argument("radius", IntegerArgumentType.integer(4, MAX_STRIP_RADIUS))
                                .executes(c -> light(c, IntegerArgumentType.getInteger(c, "radius"), false)))))
                // One argument for both forms, a radius or an ore: two arguments that both took "50" let one run and the
                // other report "This isn't a Dominion world".
                .then(Commands.literal("strip")
                        .then(Commands.argument("ore", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(plan() == null ? List.of() : oreNames(plan()), b))
                                .executes(c -> stripVein(c, 1))
                                .then(Commands.argument("number", IntegerArgumentType.integer(1))
                                        .executes(c -> stripVein(c, IntegerArgumentType.getInteger(c, "number"))))))
                .then(Commands.literal("tp").then(Commands.argument("biome", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(biomeNames(), b))
                        .executes(DominionCommands::tpBiome)))
                .then(Commands.literal("vein").then(Commands.argument("ore", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(plan() == null ? List.of() : oreNames(plan()), b))
                        .executes(c -> tpVein(c, 1))
                        .then(Commands.argument("number", IntegerArgumentType.integer(1))
                                .executes(c -> tpVein(c, IntegerArgumentType.getInteger(c, "number")))))));
    }

    /** Runs the nearest siege camp (within 64 blocks) on by this many minutes, as if a defender were online. */
    private static int siegeAdvance(CommandContext<CommandSourceStack> c, int minutes) {
        ServerLevel level = c.getSource().getLevel();
        Vec3 at = c.getSource().getPosition();
        io.github.alexlacy.dominion.siege.Sieges.Camp best = null;
        for (var camp : io.github.alexlacy.dominion.siege.Sieges.camps(c.getSource().getServer())) {
            if (camp.pos().distToCenterSqr(at) > 64 * 64) continue;
            if (best == null || camp.pos().distToCenterSqr(at) < best.pos().distToCenterSqr(at)) best = camp;
        }
        if (best == null || !(level.getBlockEntity(best.pos()) instanceof io.github.alexlacy.dominion.siege.SiegeCampBlockEntity be)) {
            c.getSource().sendFailure(Component.literal("No siege camp within 64 blocks."));
            return 0;
        }
        boolean was = be.forceOnline;
        be.forceOnline = true;
        be.advance(level, minutes * 60L);
        be.forceOnline = was;
        String now = level.getBlockEntity(best.pos()) instanceof io.github.alexlacy.dominion.siege.SiegeCampBlockEntity still ? still.status() : "The siege ended.";
        return say(c, "Ran the siege camp at " + best.pos().toShortString() + " on " + minutes + " minutes. " + now);
    }

    private static int say(CommandContext<CommandSourceStack> c, String line) {
        c.getSource().sendSuccess(() -> Component.literal(line), true);
        return 1;
    }

    /** Largest radius /dominion strip accepts: a 129-block cube, about two million blocks (a few seconds' work). */
    public static final int MAX_STRIP_RADIUS = 64;

    private static int flySpeed(CommandContext<CommandSourceStack> c, float multiplier) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = c.getSource().getPlayerOrException();
        player.getAbilities().setFlyingSpeed(0.05f * multiplier);
        player.onUpdateAbilities();
        c.getSource().sendSuccess(() -> Component.literal("Flying speed set to " + multiplier + "x (1 is normal)."), false);
        return 1;
    }

    /**
     * Removes every block that isn't ore in a box, so veins hang in the air to look at. Test worlds only:
     * it can't be undone. Returns the number of ore blocks left.
     */
    public static int strip(ServerLevel level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        minY = Math.max(minY, level.getMinY() + 1);
        maxY = Math.min(maxY, level.getMaxY() - 1);
        int ores = 0;
        net.minecraft.world.level.block.state.BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);
                    var state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (WorldgenSmoke.isOre(state)) {
                        ores++;
                    } else {
                        level.setBlock(pos, air, 2 | 16);
                    }
                }
            }
        }
        return ores;
    }

    private static int stripAround(CommandContext<CommandSourceStack> c, int r) {
        CommandSourceStack s = c.getSource();
        BlockPos p = BlockPos.containing(s.getPosition());
        int ores = strip(s.getLevel(), p.getX() - r, p.getY() - r, p.getZ() - r, p.getX() + r, p.getY() + r, p.getZ() + r);
        s.sendSuccess(() -> Component.literal("Stripped everything but ore within " + r + " blocks; " + ores + " ore blocks left."), true);
        return ores;
    }

    private static int stripVein(CommandContext<CommandSourceStack> c, int n) {
        CommandSourceStack s = c.getSource();
        String ore = StringArgumentType.getString(c, "ore");
        if (!ore.isEmpty() && ore.chars().allMatch(Character::isDigit)) {
            // /dominion strip <radius>: needs no plan, works in any world.
            int r = ore.length() > 6 ? Integer.MAX_VALUE : Integer.parseInt(ore);
            if (r < 4 || r > MAX_STRIP_RADIUS) {
                s.sendFailure(Component.literal("Strip radius can be 4 to " + MAX_STRIP_RADIUS + "."));
                return 0;
            }
            return stripAround(c, r);
        }
        if (!needPlan(s)) return 0;
        long[] v = veinChunk(plan(), ore, n);
        if (v == null) {
            s.sendFailure(Component.literal(noVein(plan(), ore, n)));
            return 0;
        }
        ServerLevel level = s.getServer().overworld();
        OreVeinPiece.Shape shape = OreVeinStructure.shapeIn(level, plan(), veinName(plan(), ore), (int) v[0], (int) v[1]);
        var box = shape.box();
        int ores = strip(level, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        int x = shape.x(), z = shape.z(), y = box.maxY() + 6;
        s.getServer().getCommands().performPrefixedCommand(s, "execute in minecraft:overworld run tp @s " + x + " " + y + " " + z);
        s.sendSuccess(() -> Component.literal(String.format("Stripped %s vein %d (%d x %d x %d blocks); %d ore blocks left. You're above it.",
                ore, n, box.getXSpan(), box.getYSpan(), box.getZSpan(), ores)), true);
        return ores;
    }

    /** Toggles endless night vision without particles. */
    private static int nightVision(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = c.getSource().getPlayerOrException();
        boolean on = !player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        if (on) {
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, -1, 0, false, false));
        } else {
            player.removeEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        }
        c.getSource().sendSuccess(() -> Component.literal("Night vision " + (on ? "on." : "off.")), false);
        return on ? 1 : 0;
    }

    /** Fills air within the radius with invisible light blocks every 6 blocks (or removes them again). */
    public static int lightUp(ServerLevel level, BlockPos centre, int r, boolean place) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var light = net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        int changed = 0;
        int step = place ? 6 : 1;
        for (int x = -r; x <= r; x += step) {
            for (int y = -r; y <= r; y += step) {
                for (int z = -r; z <= r; z += step) {
                    pos.set(centre.getX() + x, centre.getY() + y, centre.getZ() + z);
                    if (pos.getY() <= level.getMinY() || pos.getY() >= level.getMaxY()) continue;
                    var state = level.getBlockState(pos);
                    if (place && state.isAir()) {
                        level.setBlock(pos, light, 2);
                        changed++;
                    } else if (!place && state.is(net.minecraft.world.level.block.Blocks.LIGHT)) {
                        level.setBlock(pos, air, 2);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    private static int light(CommandContext<CommandSourceStack> c, int r, boolean place) {
        CommandSourceStack s = c.getSource();
        int n = lightUp(s.getLevel(), BlockPos.containing(s.getPosition()), r, place);
        s.sendSuccess(() -> Component.literal(place ? "Placed " + n + " light blocks within " + r + " blocks (invisible; /dominion light clear " + r + " removes them)."
                : "Removed " + n + " light blocks."), true);
        return n;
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
        var set = plan.veinChunks().get(veinName(plan, ore));
        if (set == null || n > set.size()) return null;
        List<Long> sorted = new ArrayList<>(set);
        sorted.sort((a, b) -> Long.compare(dist2(a), dist2(b)));
        long c = sorted.get(n - 1);
        return new long[] {ContinentPlan.unpackX(c), ContinentPlan.unpackZ(c), set.size()};
    }

    /** The vein an ore is found in: its own, or the vein it's mixed into (emerald runs in the redstone veins). */
    static String veinName(ContinentPlan plan, String ore) {
        String o = ore.toLowerCase(Locale.ROOT);
        if (plan.veinChunks().containsKey(o)) return o;
        for (var e : OreVeinPiece.MIXED.entrySet()) if (e.getValue().equals(o)) return e.getKey();
        return o;
    }

    /** The ores the vein commands know: every vein, and the ores mixed into one ("emerald (in redstone)"). */
    private static List<String> oreNames(ContinentPlan plan) {
        List<String> out = new ArrayList<>(plan.veinChunks().keySet());
        for (var e : OreVeinPiece.MIXED.entrySet()) if (plan.veinChunks().containsKey(e.getKey())) out.add(e.getValue());
        return out;
    }

    /** Why a vein command found nothing: a number too big for a radius, or no such ore or vein. */
    private static String noVein(ContinentPlan plan, String ore, int n) {
        if (ore.chars().allMatch(Character::isDigit)) return "Strip radius can be 4 to " + MAX_STRIP_RADIUS + ".";
        var set = plan.veinChunks().get(veinName(plan, ore));
        if (set != null) return "There are only " + set.size() + " " + ore + " veins.";
        List<String> names = new ArrayList<>(plan.veinChunks().keySet());
        for (var e : OreVeinPiece.MIXED.entrySet()) if (plan.veinChunks().containsKey(e.getKey())) names.add(e.getValue() + " (in " + e.getKey() + " veins)");
        return "No " + ore + " veins. Ores: " + String.join(", ", names) + ".";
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
            s.sendFailure(Component.literal(noVein(plan(), ore, n)));
            return 0;
        }
        int x = (int) v[0] * 16 + 8, z = (int) v[1] * 16 + 8;
        var spec = OreVeinStructure.spec(plan(), veinName(plan(), ore));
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
