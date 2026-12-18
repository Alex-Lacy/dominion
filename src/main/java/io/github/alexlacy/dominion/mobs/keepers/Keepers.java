package io.github.alexlacy.dominion.mobs.keepers;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.KeeperRules;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.worldgen.ActivePlan;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Sends the keepers, in Dominion worlds only.
 *
 * Keeper of the Void: once a survival player has been above the Nether roof for a few seconds and no keeper is
 * there, one appears beside them (KeeperOfTheVoid does the hunting and leaves when the roof is empty).
 *
 * Keeper of the Sea: a survival player three quarters of the spawn distance out to sea hears a deep call from
 * further out every half minute or so (not during the cooldown, when nothing will come). Past the spawn
 * distance for a few seconds, the keeper rises about 60 blocks seaward of them and attacks. One at a time.
 * Killed, it counts toward stronger keepers and starts the cooldown; if it's lost some other way (its prey got
 * away, the chunk unloaded, the server stopped) another comes the next time someone is out there.
 */
public final class Keepers {
    private Keepers() {}

    private static final int CHECK_EVERY = 20;
    private static final int CALL_EVERY = 600;

    /** Game time each player was first seen on the roof / past the sea spawn distance this time out. */
    private static final Map<UUID, Long> ON_ROOF_SINCE = new HashMap<>(), FAR_OUT_SINCE = new HashMap<>();
    /** Game time each player last heard the call. */
    private static final Map<UUID, Long> LAST_CALL = new HashMap<>();

    public static void register(IEventBus modBus, IEventBus gameBus) {
        KeeperRegistry.register(modBus);
        KeeperChest.register(gameBus);
        gameBus.addListener(Keepers::onTick);
        gameBus.addListener(Keepers::onIncoming);
        gameBus.addListener(Keepers::onDamaged);
        gameBus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> VOID_HURT.remove(e.getEntity().getUUID()));
        gameBus.addListener(Keepers::onDeath);
        gameBus.addListener(Keepers::onCommands);
        gameBus.addListener((ServerStoppedEvent e) -> {
            ON_ROOF_SINCE.clear();
            VOID_HURT.clear();
            FAR_OUT_SINCE.clear();
            LAST_CALL.clear();
        });
    }

    // ------------------------------------------------------------------ config, read safely

    static int voidCeilingSetting() {
        try {
            return KeeperConfig.VOID_CEILING.getAsInt();
        } catch (IllegalStateException e) {
            return -1;
        }
    }

    static double voidTeleportDistance() {
        return KeeperConfig.VOID_TELEPORT.getAsInt();
    }

    /** Ticks the keeper's prey may go unhurt by it before it turns to someone else on the roof; 0 never. */
    static int voidSwitchTicks() {
        try {
            return KeeperConfig.VOID_SWITCH.getAsInt() * 20;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    /** Server tick at which each player last took damage from a Keeper of the Void (its skulls, blasts or withering). */
    static final java.util.Map<java.util.UUID, Integer> VOID_HURT = new java.util.HashMap<>();

    static int lastHurtByVoid(Player p) {
        return VOID_HURT.getOrDefault(p.getUUID(), Integer.MIN_VALUE);
    }

    static void onDamaged(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) || event.getInflictedDamage() <= 0) return;
        var source = event.getSource();
        if (source.getEntity() instanceof KeeperOfTheVoid || source.getDirectEntity() instanceof KeeperOfTheVoid
                || source.is(net.minecraft.world.damagesource.DamageTypes.WITHER)) {
            VOID_HURT.put(p.getUUID(), p.level().getServer().getTickCount());
        }
    }

    static int voidLingerTicks() {
        return KeeperConfig.VOID_LINGER.getAsInt() * 20;
    }

    /** The plan when this server's overworld is a Dominion world, else null (keepers never come). */
    static @Nullable ContinentPlan plan() {
        return ActivePlan.get();
    }

    static boolean survival(Player p) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    /** Blocks past the coast, or -infinity outside a Dominion overworld. */
    static double offshore(Level level, Entity e) {
        ContinentPlan plan = plan();
        if (plan == null || level.dimension() != Level.OVERWORLD) return Double.NEGATIVE_INFINITY;
        return KeeperRules.offshore(e.getX(), e.getZ(), plan.continentRadius());
    }

    static double seaSpawnDistance() {
        ContinentPlan plan = plan();
        return plan == null ? Double.POSITIVE_INFINITY : KeeperRules.spawnDistance(plan.continentRadius(), KeeperConfig.SEA_SPAWN_WIDTHS.getAsDouble());
    }

    static double seaCallDistance() {
        return seaSpawnDistance() * KeeperConfig.SEA_CALL_FRACTION.getAsDouble();
    }

    /** Whether the Keeper of the Sea may hunt this player: survival, in the overworld, at least the call distance out. */
    static boolean huntableAtSea(ServerLevel level, Player p) {
        return survival(p) && p.level() == level && offshore(level, p) >= seaCallDistance();
    }

    // ------------------------------------------------------------------ the tick

    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_EVERY != 0 || plan() == null) return;
        try {
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null && KeeperConfig.VOID_ENABLED.getAsBoolean()) tickVoid(nether);
            if (KeeperConfig.SEA_ENABLED.getAsBoolean()) tickSea(server.overworld());
        } catch (IllegalStateException e) {
            // Config not loaded yet.
        }
    }

    static void tickVoid(ServerLevel nether) {
        long now = nether.getGameTime();
        int ceiling = KeeperRules.ceiling(voidCeilingSetting(), nether.dimensionType().logicalHeight());
        ServerPlayer first = null;
        long firstSince = Long.MAX_VALUE;
        for (ServerPlayer p : nether.players()) {
            if (!KeeperOfTheVoid.onRoof(p, ceiling)) {
                ON_ROOF_SINCE.remove(p.getUUID());
                continue;
            }
            long since = ON_ROOF_SINCE.computeIfAbsent(p.getUUID(), k -> now);
            if (since < firstSince) {
                firstSince = since;
                first = p;
            }
        }
        // Players who left the Nether don't stay "on the roof".
        ON_ROOF_SINCE.keySet().removeIf(u -> nether.getPlayerByUUID(u) == null);
        if (first == null || now - firstSince < KeeperConfig.VOID_DELAY.getAsInt() * 20L) return;
        if (!living(nether, KeeperRegistry.KEEPER_OF_THE_VOID.get()).isEmpty()) return;
        KeeperOfTheVoid keeper = KeeperRegistry.KEEPER_OF_THE_VOID.get().create(nether, EntitySpawnReason.EVENT);
        if (keeper == null) return;
        keeper.snapTo(first.getX(), Math.max(ceiling, first.getY() + 4), first.getZ(), 0, 0);
        nether.addFreshEntity(keeper);
        keeper.setTarget(first);
        keeper.appearBeside(nether, first, ceiling);
        Dominion.LOGGER.info("Keeper of the Void came for {} on the Nether roof", first.getGameProfile().name());
    }

    static void tickSea(ServerLevel level) {
        long now = level.getGameTime();
        KeeperState state = state(level.getServer());
        boolean cooling = KeeperRules.cooldownLeft(now, state.seaCooldownUntil()) > 0;
        double call = seaCallDistance(), spawn = seaSpawnDistance();
        List<? extends KeeperOfTheSea> keepers = living(level, KeeperRegistry.KEEPER_OF_THE_SEA.get());
        ServerPlayer first = null;
        long firstSince = Long.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            double off = survival(p) ? offshore(level, p) : Double.NEGATIVE_INFINITY;
            if (off < spawn) FAR_OUT_SINCE.remove(p.getUUID());
            if (off < call) continue;
            // The call: from further out, every half minute, while something could still come.
            if (!cooling && keepers.isEmpty() && now - LAST_CALL.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) >= CALL_EVERY) {
                LAST_CALL.put(p.getUUID(), now);
                callTo(level, p, 48);
            }
            if (off >= spawn) {
                long since = FAR_OUT_SINCE.computeIfAbsent(p.getUUID(), k -> now);
                if (since < firstSince) {
                    firstSince = since;
                    first = p;
                }
            }
        }
        FAR_OUT_SINCE.keySet().removeIf(u -> level.getPlayerByUUID(u) == null);
        LAST_CALL.keySet().removeIf(u -> level.getPlayerByUUID(u) == null);
        // A keeper left behind (its prey outran it into chunks nobody is near) catches up rather than freezing.
        for (KeeperOfTheSea k : keepers) {
            if (k.getTarget() instanceof Player prey && k.distanceTo(prey) > 112) rise(level, k, prey, 72, true);
        }
        if (first == null || cooling || !keepers.isEmpty() || now - firstSince < KeeperConfig.SEA_DELAY.getAsInt() * 20L) return;
        spawnSea(level, first, state);
    }

    /** Sends a Keeper of the Sea for this player now (also /dominion keepers sea). */
    public static @Nullable KeeperOfTheSea spawnSea(ServerLevel level, ServerPlayer prey, KeeperState state) {
        KeeperOfTheSea keeper = KeeperRegistry.KEEPER_OF_THE_SEA.get().create(level, EntitySpawnReason.EVENT);
        if (keeper == null) return null;
        int strength = KeeperRules.strength(state.seaKills(), KeeperConfig.SEA_KILLS_PER_DOUBLING.getAsInt(), KeeperConfig.SEA_MAX_DOUBLINGS.getAsInt());
        keeper.configure(strength, KeeperConfig.SEA_HEALTH.getAsDouble(), KeeperConfig.SEA_ARMOR.getAsDouble(), KeeperConfig.SEA_RAM.getAsDouble());
        if (!rise(level, keeper, prey, 60, false)) return null;
        level.addFreshEntity(keeper);
        keeper.setTarget(prey);
        callTo(level, prey, 24);
        Dominion.LOGGER.info("Keeper of the Sea (x{}) rose for {} {} blocks offshore", strength, prey.getGameProfile().name(), (int) offshore(level, prey));
        return keeper;
    }

    /**
     * Puts the keeper dist blocks seaward of the prey (closer if that isn't ticking), under the waves or at the
     * prey's height if it flies. False if there's nowhere ticking to put it.
     */
    static boolean rise(ServerLevel level, KeeperOfTheSea keeper, Player prey, double dist, boolean inWorld) {
        int sea = level.getSeaLevel();
        double y = KeeperOfTheSea.airborne(prey, sea) ? prey.getY() : Math.min(sea - 8, prey.getY() - 4);
        y = Math.max(level.getMinY() + 8, y);
        for (double d = dist; d >= 16; d -= 12) {
            double[] at = KeeperRules.seaward(prey.getX(), prey.getZ(), d);
            if (!level.isPositionEntityTicking(BlockPos.containing(at[0], y, at[1]))) continue;
            float yaw = (float) (Math.atan2(prey.getZ() - at[1], prey.getX() - at[0]) * 180 / Math.PI) - 90;
            if (inWorld) keeper.teleportTo(at[0], y, at[1]);
            else keeper.snapTo(at[0], y, at[1], yaw, 0);
            return true;
        }
        return false;
    }

    /** The deep call, from dist blocks further out to sea than the player. Heard by anyone nearby. */
    static void callTo(ServerLevel level, Player p, double dist) {
        double[] at = KeeperRules.seaward(p.getX(), p.getZ(), dist);
        double y = Math.min(p.getY(), level.getSeaLevel());
        level.playSound(null, at[0], y, at[1], SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(6), SoundSource.HOSTILE, 16.0f, 0.5f);
        level.playSound(null, at[0], y, at[1], SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 16.0f, 0.5f);
    }

    static <T extends Entity> List<? extends T> living(ServerLevel level, net.minecraft.world.entity.EntityType<T> type) {
        return level.getEntities(type, Entity::isAlive);
    }

    static KeeperState state(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(KeeperState.TYPE);
    }

    // ------------------------------------------------------------------ damage and death

    /** The Keeper of the Void's skulls and their blasts hit harder than a wither's. */
    static void onIncoming(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof KeeperOfTheVoid) {
            try {
                event.setAmount((float) (event.getAmount() * KeeperConfig.VOID_DAMAGE.getAsDouble()));
            } catch (IllegalStateException ignored) {
                // Config not loaded.
            }
        }
    }

    /** A Keeper of the Sea killed (by anything but /kill) counts, and starts the cooldown. */
    static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof KeeperOfTheSea keeper) || !(keeper.level() instanceof ServerLevel level)) return;
        if (event.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)) return;
        KeeperState state = state(level.getServer());
        long until = level.getGameTime() + KeeperConfig.SEA_COOLDOWN.getAsInt() * 60L * 20L;
        state.killedSea(until);
        Dominion.LOGGER.info("Keeper of the Sea (x{}) killed; {} killed so far", keeper.strength(), state.seaKills());
    }

    // ------------------------------------------------------------------ commands

    static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("dominion")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("keepers")
                        .executes(c -> status(c.getSource()))
                        .then(Commands.literal("reset").executes(c -> {
                            state(c.getSource().getServer()).set(0, 0);
                            return say(c.getSource(), "Keepers of the Sea killed set to 0; no cooldown.");
                        }))
                        .then(Commands.literal("kills").then(Commands.argument("kills", IntegerArgumentType.integer(0, 1000)).executes(c -> {
                            KeeperState s = state(c.getSource().getServer());
                            s.set(IntegerArgumentType.getInteger(c, "kills"), s.seaCooldownUntil());
                            return status(c.getSource());
                        })))
                        .then(Commands.literal("sea").executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return say(c.getSource(), "Only in the overworld.");
                            KeeperOfTheSea k = spawnSea(level, p, state(c.getSource().getServer()));
                            return say(c.getSource(), k == null ? "Nowhere to put it." : "A Keeper of the Sea (x" + k.strength() + ") rises.");
                        }))));
    }

    static int status(CommandSourceStack src) {
        MinecraftServer server = src.getServer();
        KeeperState s = state(server);
        long left = KeeperRules.cooldownLeft(server.overworld().getGameTime(), s.seaCooldownUntil());
        int strength = KeeperRules.strength(s.seaKills(), KeeperConfig.SEA_KILLS_PER_DOUBLING.getAsInt(), KeeperConfig.SEA_MAX_DOUBLINGS.getAsInt());
        StringBuilder sb = new StringBuilder();
        if (plan() == null) sb.append("Not a Dominion world: no keepers come.\n");
        sb.append("Keepers of the Sea killed: ").append(s.seaKills()).append("; the next is x").append(strength).append('\n');
        sb.append(left > 0 ? "Cooldown: " + (left / 20 / 60) + " min " + (left / 20 % 60) + " s left\n" : "No cooldown\n");
        if (plan() != null) {
            sb.append("It calls at ").append((int) seaCallDistance()).append(" and comes at ").append((int) seaSpawnDistance()).append(" blocks past the coast");
            if (src.getEntity() instanceof Player p && p.level().dimension() == Level.OVERWORLD) {
                sb.append("; you are ").append((int) offshore(p.level(), p)).append(" out");
            }
        }
        return say(src, sb.toString().strip());
    }

    private static int say(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
