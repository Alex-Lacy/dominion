package io.github.alexlacy.dominion.score;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.claims.Claims;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.TokenMobs;
import io.github.alexlacy.dominion.core.Victory;
import io.github.alexlacy.dominion.mobs.TokenMobEvents;
import io.github.alexlacy.dominion.mobs.TokenMobRegistry;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.worldgen.ActivePlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Victory points in a Dominion world (rules in core.Victory). Every 5 seconds it notes the regions online
 * players stand in, checks achievements and advancements, moves the Largest Territory, refreshes the sidebar
 * and announces the first player to reach the target. Achievements also show as advancements (dominion:*),
 * for the toast and the advancement tab.
 */
public final class VictoryPoints {
    private VictoryPoints() {}

    static final String OBJECTIVE = "dominion_vp";
    private static @Nullable ScoreState state;
    private static @Nullable MinecraftServer server;
    /** Token mob ids this world has (their biome is in the plan). */
    private static Set<String> worldTokens = Set.of();
    /** Land regions of the continent, by index. */
    private static Set<Integer> landRegions = Set.of();
    /** Every vanilla advancement with a display (recipes have none), for "all advancements". */
    private static List<AdvancementHolder> vanilla = List.of();
    private static final Map<UUID, Integer> lastTotals = new HashMap<>();

    public static void register(IEventBus gameBus) {
        gameBus.addListener((ServerStartedEvent e) -> start(e.getServer()));
        gameBus.addListener((ServerStoppedEvent e) -> stop());
        gameBus.addListener(VictoryPoints::onTick);
        gameBus.addListener(VictoryPoints::onDeath);
    }

    static boolean active() {
        return state != null && server != null && Claims.session() != null && DominionConfig.VICTORY_POINTS.getAsBoolean();
    }

    static void start(MinecraftServer s) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null || Claims.session() == null) {
            stop();
            return;
        }
        server = s;
        state = s.overworld().getDataStorage().computeIfAbsent(ScoreState.TYPE);
        Set<String> biomes = plan.allBiomes();
        Set<String> tokens = new HashSet<>();
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.naturalTokens()) if (biomes.contains(t.biome())) tokens.add(t.id());
        worldTokens = Set.copyOf(tokens);
        Set<Integer> land = new HashSet<>();
        plan.regions().forEach(r -> land.add(r.index()));
        landRegions = Set.copyOf(land);
        List<AdvancementHolder> v = new ArrayList<>();
        for (AdvancementHolder h : s.getAdvancements().getAllAdvancements()) {
            if (h.id().getNamespace().equals("minecraft") && h.value().display().isPresent()) v.add(h);
        }
        vanilla = List.copyOf(v);
        lastTotals.clear();
        Dominion.LOGGER.info("Dominion victory points: {} token mobs and {} regions in this world, {} vanilla advancements, target {}",
                worldTokens.size(), landRegions.size(), vanilla.size(), DominionConfig.VICTORY_TARGET.getAsInt());
    }

    static void stop() {
        state = null;
        server = null;
        worldTokens = Set.of();
        landRegions = Set.of();
        vanilla = List.of();
        lastTotals.clear();
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (!active() || event.getServer().getTickCount() % 100 != 0) return;
        update();
    }

    /** One pass: regions, achievements, Largest Territory, sidebar, winner. */
    public static void update() {
        if (!active()) return;
        ContinentPlan plan = ActivePlan.get();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (plan != null && p.level() == server.overworld()) {
                var r = plan.regionAt(p.getX(), p.getZ());
                if (r != null && plan.regions().contains(r)) state.visit(p.getUUID(), r.index());
            }
            checkAchievements(p);
        }
        Map<UUID, Integer> sizes = cellCounts();
        UUID before = state.largest();
        UUID now = Victory.largest(sizes, before);
        if (!java.util.Objects.equals(before, now)) {
            state.setLargest(now);
            if (now != null) broadcast(Claims.nameOf(now) + " now holds the Largest Territory (" + sizes.get(now) + " cells, +" + Victory.LARGEST_VP + " VP).");
            else if (before != null) broadcast(Claims.nameOf(before) + " no longer holds the Largest Territory.");
        }
        Map<UUID, Victory.Score> scores = new LinkedHashMap<>();
        for (UUID u : sizes.keySet()) scores.put(u, score(u));
        sidebar(scores);
        int target = DominionConfig.VICTORY_TARGET.getAsInt();
        if (target > 0 && state.winner() == null) {
            UUID best = null;
            int bestVp = -1;
            for (var e : scores.entrySet()) {
                int t = e.getValue().total();
                if (t >= target && t > bestVp) {
                    best = e.getKey();
                    bestVp = t;
                }
            }
            if (best != null) {
                state.setWinner(best);
                broadcast(Claims.nameOf(best) + " has reached " + bestVp + " victory points and wins this game of Dominion! Play on as long as you like.");
            }
        }
    }

    /** Cells per player with land. */
    static Map<UUID, Integer> cellCounts() {
        Map<UUID, Integer> sizes = new HashMap<>();
        for (UUID u : Claims.session().state().map().all().values()) sizes.merge(u, 1, Integer::sum);
        return sizes;
    }

    /** Cells per main biome for a player. */
    static Map<String, Integer> biomeCells(UUID player) {
        var s = Claims.session();
        Map<String, Integer> out = new HashMap<>();
        for (CellPos c : s.state().map().cellsOf(player)) out.merge(s.survey().cell(c).mainBiome(), 1, Integer::sum);
        return out;
    }

    public static Victory.Score score(UUID player) {
        int achievements = state == null ? 0 : (int) Victory.ACHIEVEMENTS.stream().filter(a -> state.earned(player).contains(a.id())).count();
        int hard = 0;
        boolean all = false;
        if (state != null) {
            for (String[] h : Victory.HARD_VANILLA) if (state.earned(player).contains(h[0])) hard++;
            all = state.earned(player).contains("all_vanilla");
        }
        int offerings = state == null ? 0 : io.github.alexlacy.dominion.core.Offerings.points(state.offerings(player).made(), DominionConfig.OFFERINGS_PER_POINT.getAsInt());
        return new Victory.Score(Victory.biomePoints(biomeCells(player)), state != null && player.equals(state.largest()), achievements, hard, all, offerings);
    }

    /** Altar offerings this player has made; null when victory points are off (offerings need them). */
    public static io.github.alexlacy.dominion.core.Offerings.@org.jspecify.annotations.Nullable Tally offerings(UUID player) {
        return active() ? state.offerings(player) : null;
    }

    /** Records an offering for this period, and says so when it brings a point. */
    public static void offered(ServerPlayer p, long period) {
        if (!active()) return;
        int per = DominionConfig.OFFERINGS_PER_POINT.getAsInt();
        int before = io.github.alexlacy.dominion.core.Offerings.points(state.offerings(p.getUUID()).made(), per);
        state.offered(p.getUUID(), period);
        int after = io.github.alexlacy.dominion.core.Offerings.points(state.offerings(p.getUUID()).made(), per);
        if (after > before) broadcast(p.getName().getString() + " has made " + state.offerings(p.getUUID()).made() + " offerings at their altar (+1 VP).");
        update();
    }

    /** Vanilla advancements and Dominion achievements, for an online player. Earned ones are remembered even offline. */
    static void checkAchievements(ServerPlayer p) {
        UUID u = p.getUUID();
        var adv = p.getAdvancements();
        for (String[] h : Victory.HARD_VANILLA) {
            if (state.earned(u).contains(h[0])) continue;
            AdvancementHolder holder = server.getAdvancements().get(Identifier.parse(h[0]));
            if (holder != null && adv.getOrStartProgress(holder).isDone() && state.earn(u, h[0])) {
                broadcast(p.getName().getString() + " completed " + h[1] + " (+1 VP).");
            }
        }
        if (!state.earned(u).contains("all_vanilla") && !vanilla.isEmpty()) {
            boolean all = true;
            for (AdvancementHolder h : vanilla) {
                if (!adv.getOrStartProgress(h).isDone()) {
                    all = false;
                    break;
                }
            }
            if (all && state.earn(u, "all_vanilla")) broadcast(p.getName().getString() + " has every vanilla advancement (+" + Victory.ALL_VANILLA_VP + " VP).");
        }
        if (Victory.trophyHunterDone(state.kills(u), worldTokens)) award(p, "trophy_hunter");
        if (!landRegions.isEmpty() && state.regions(u).containsAll(landRegions)) award(p, "surveyor");
        if (Claims.session().state().map().cellsOf(u).size() >= Victory.DOMINION_CELLS) award(p, "dominion");
        for (String id : state.earned(u)) grantAdvancement(p, id);
    }

    /** Awards a Dominion achievement (once), with a broadcast and its advancement toast. */
    public static void award(ServerPlayer p, String id) {
        if (!active()) return;
        if (!state.earn(p.getUUID(), id)) return;
        String title = Victory.ACHIEVEMENTS.stream().filter(a -> a.id().equals(id)).map(Victory.Achievement::title).findFirst().orElse(id);
        broadcast(p.getName().getString() + " earned " + title + " (+1 VP).");
        grantAdvancement(p, id);
    }

    private static void grantAdvancement(ServerPlayer p, String id) {
        if (id.contains(":") || id.equals("all_vanilla") || p instanceof net.neoforged.neoforge.common.util.FakePlayer) return;
        AdvancementHolder root = server.getAdvancements().get(Identifier.fromNamespaceAndPath(Dominion.MODID, "root"));
        if (root != null) p.getAdvancements().award(root, "joined");
        AdvancementHolder h = server.getAdvancements().get(Identifier.fromNamespaceAndPath(Dominion.MODID, id));
        if (h != null && !p.getAdvancements().getOrStartProgress(h).isDone()) p.getAdvancements().award(h, "earned");
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!active() || !(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        TokenMobs.Token t = TokenMobEvents.token(event.getEntity().getType());
        if (t == null || !t.natural() || !state.kill(p.getUUID(), t.id())) return;
        int have = 0;
        for (String k : state.kills(p.getUUID())) if (worldTokens.contains(k)) have++;
        p.sendSystemMessage(Component.literal("Trophy: " + t.id().replace('_', ' ') + " (" + have + " of " + worldTokens.size() + " token mobs in this world).").withStyle(net.minecraft.ChatFormatting.GOLD));
        if (Victory.trophyHunterDone(state.kills(p.getUUID()), worldTokens)) award(p, "trophy_hunter");
    }

    /** For the smoke test: are Dominion's advancements loaded, and is the sidebar objective up? */
    public static String selfCheck() {
        if (!active()) return "inactive";
        int loaded = 0;
        for (Victory.Achievement a : Victory.ACHIEVEMENTS) {
            if (server.getAdvancements().get(Identifier.fromNamespaceAndPath(Dominion.MODID, a.id())) != null) loaded++;
        }
        boolean root = server.getAdvancements().get(Identifier.fromNamespaceAndPath(Dominion.MODID, "root")) != null;
        return "advancements " + loaded + "/" + Victory.ACHIEVEMENTS.size() + (root ? " + root" : " NO ROOT")
                + ", sidebar " + (server.getScoreboard().getObjective(OBJECTIVE) != null) + ", tokens " + worldTokens.size()
                + ", regions " + landRegions.size() + ", vanilla " + vanilla.size();
    }

    private static void sidebar(Map<UUID, Victory.Score> scores) {
        var board = server.getScoreboard();
        Objective obj = board.getObjective(OBJECTIVE);
        if (!DominionConfig.VP_SIDEBAR.getAsBoolean()) {
            if (obj != null) board.removeObjective(obj);
            return;
        }
        if (obj == null) {
            obj = board.addObjective(OBJECTIVE, ObjectiveCriteria.DUMMY, Component.literal("Victory Points"), ObjectiveCriteria.RenderType.INTEGER, false, null);
            lastTotals.clear(); // a new board starts empty: write every score again
        }
        if (board.getDisplayObjective(DisplaySlot.SIDEBAR) == null) board.setDisplayObjective(DisplaySlot.SIDEBAR, obj);
        for (var e : scores.entrySet()) {
            int total = e.getValue().total();
            Integer last = lastTotals.put(e.getKey(), total);
            if (last != null && last == total) continue;
            board.getOrCreatePlayerScore(ScoreHolder.forNameOnly(Claims.nameOf(e.getKey())), obj).set(total);
        }
    }

    private static String days(int n) {
        return n == 1 ? "1 day" : n + " days";
    }

    private static void broadcast(String msg) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
    }

    /** The breakdown for /claim score: everyone's totals, then the asker's parts and what's left. */
    public static String describe(ServerPlayer asker) {
        if (!active()) return "Victory points are off (victoryPoints in config/dominion-synced.toml) or this isn't a Dominion world.";
        update();
        StringBuilder sb = new StringBuilder();
        int target = DominionConfig.VICTORY_TARGET.getAsInt();
        sb.append("Victory points").append(target > 0 ? " (first to " + target + " wins)" : "").append(":\n");
        List<Map.Entry<UUID, Integer>> rows = new ArrayList<>();
        for (UUID u : cellCounts().keySet()) rows.add(Map.entry(u, score(u).total()));
        rows.sort((a, b) -> b.getValue() - a.getValue());
        for (var r : rows) sb.append("  ").append(Claims.nameOf(r.getKey())).append(": ").append(r.getValue()).append('\n');
        if (state.winner() != null) sb.append("Winner: ").append(Claims.nameOf(state.winner())).append('\n');
        UUID u = asker.getUUID();
        Victory.Score s = score(u);
        List<String> biomes = Victory.scoringBiomes(biomeCells(u));
        sb.append("You: ").append(s.total()).append(" VP\n");
        sb.append("  Biomes (").append(Victory.BIOME_CELLS).append("+ cells each): ").append(s.biomes())
                .append(biomes.isEmpty() ? "" : " - " + String.join(", ", biomes.stream().map(b -> b.replace("minecraft:", "").replace('_', ' ')).toList())).append('\n');
        sb.append("  Largest Territory: ").append(s.largest() ? "yours, +" + Victory.LARGEST_VP
                : state.largest() == null ? "nobody yet (" + Victory.LARGEST_MIN + "+ cells and the most)" : Claims.nameOf(state.largest())).append('\n');
        int offerDays = DominionConfig.OFFERING_DAYS.getAsInt(), perPoint = DominionConfig.OFFERINGS_PER_POINT.getAsInt();
        if (offerDays > 0 && perPoint > 0) {
            var tally = state.offerings(u);
            long now = System.currentTimeMillis();
            sb.append("  Altar offerings: ").append(tally.made()).append(" made, +").append(s.offerings()).append(" (1 VP for every ").append(perPoint).append("); ")
                    .append(tally.due(io.github.alexlacy.dominion.core.Offerings.period(now, offerDays)) ? "one is open now, at your Founding Altar"
                            : "the next opens in " + days(io.github.alexlacy.dominion.core.Offerings.daysUntilNext(now, offerDays))).append('\n');
        }
        sb.append("  Dominion achievements:\n");
        for (Victory.Achievement a : Victory.ACHIEVEMENTS) {
            boolean done = state.earned(u).contains(a.id());
            String progress = switch (a.id()) {
                case "trophy_hunter" -> " (" + state.kills(u).stream().filter(worldTokens::contains).count() + "/" + worldTokens.size() + ")";
                case "surveyor" -> " (" + state.regions(u).stream().filter(landRegions::contains).count() + "/" + landRegions.size() + ")";
                case "dominion" -> " (" + Claims.session().state().map().cellsOf(u).size() + "/" + Victory.DOMINION_CELLS + ")";
                default -> "";
            };
            sb.append("    ").append(done ? "[x] " : "[ ] ").append(a.title()).append(": ").append(a.description()).append(done ? "" : progress).append('\n');
        }
        sb.append("  Hard advancements:\n");
        for (String[] h : Victory.HARD_VANILLA) sb.append("    ").append(state.earned(u).contains(h[0]) ? "[x] " : "[ ] ").append(h[1]).append('\n');
        sb.append("    ").append(s.allVanilla() ? "[x] " : "[ ] ").append("Every vanilla advancement (+").append(Victory.ALL_VANILLA_VP).append(")");
        return sb.toString();
    }
}
