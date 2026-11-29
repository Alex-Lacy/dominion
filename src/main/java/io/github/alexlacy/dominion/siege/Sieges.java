package io.github.alexlacy.dominion.siege;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.claims.Claims;
import io.github.alexlacy.dominion.core.CellPos;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * Siege camps (behind the siegeCamps config switch, for testing). A camp set in the wilderness or the attacker's own
 * land, beside someone's
 * bought cell takes that cell after siegeHours of the defender's online time (or an Alliance ally's), eating
 * food from its supplies each hour. Anyone can break it or empty its supplies; out of food it collapses.
 * Rules that keep it from being spammed: one camp per attacker, one siege per defender at a time, a cooldown
 * for both after any siege ends, and founding and
 * outpost cells (the altar's) can never be taken.
 *
 * <p>This class keeps the register of camps and cooldowns; {@link SiegeCampBlockEntity} runs each camp.
 */
public final class Sieges {
    private Sieges() {}

    /** How far (blocks) from the target cell a camp may stand. */
    public static final int REACH = 8;

    public record Camp(UUID attacker, UUID defender, BlockPos pos, CellPos target) {}

    public static final class Data extends SavedData {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("sieges").forGetter(Data::format)
        ).apply(i, Data::parse));
        public static final SavedDataType<Data> TYPE = new SavedDataType<>(Identifier.parse("dominion:sieges"), Data::new, CODEC);

        final Map<UUID, Camp> camps = new HashMap<>();
        /** Attacker -> when they may besiege again; defender -> when they may be besieged again (ms). */
        final Map<UUID, Long> cooldown = new HashMap<>(), shield = new HashMap<>();

        public Data() {}

        String format() {
            StringBuilder sb = new StringBuilder();
            camps.values().forEach(c -> sb.append("camp ").append(c.attacker).append(' ').append(c.defender).append(' ')
                    .append(c.pos.getX()).append(' ').append(c.pos.getY()).append(' ').append(c.pos.getZ()).append(' ')
                    .append(c.target.x()).append(' ').append(c.target.z()).append('\n'));
            cooldown.forEach((u, t) -> sb.append("cooldown ").append(u).append(' ').append(t).append('\n'));
            shield.forEach((u, t) -> sb.append("shield ").append(u).append(' ').append(t).append('\n'));
            return sb.toString();
        }

        static Data parse(String text) {
            Data d = new Data();
            for (String line : text.split("\n")) {
                String[] f = line.strip().split(" ");
                try {
                    if (f[0].equals("camp") && f.length == 8) {
                        UUID a = UUID.fromString(f[1]);
                        d.camps.put(a, new Camp(a, UUID.fromString(f[2]), new BlockPos(Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5])),
                                new CellPos(Integer.parseInt(f[6]), Integer.parseInt(f[7]))));
                    } else if (f[0].equals("cooldown") && f.length == 3) {
                        d.cooldown.put(UUID.fromString(f[1]), Long.parseLong(f[2]));
                    } else if (f[0].equals("shield") && f.length == 3) {
                        d.shield.put(UUID.fromString(f[1]), Long.parseLong(f[2]));
                    }
                } catch (IllegalArgumentException ignored) {
                    // a damaged line is skipped
                }
            }
            return d;
        }
    }

    static Data data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
    }

    public static boolean enabled() {
        return DominionConfig.SIEGE_CAMPS.getAsBoolean();
    }

    static long now() {
        return System.currentTimeMillis();
    }

    /** The bought cell, owned by someone else, that a camp at pos would besiege (the nearest), or null. */
    public static @Nullable CellPos targetFor(BlockPos pos, UUID attacker) {
        var s = Claims.session();
        if (s == null) return null;
        CellPos best = null;
        int bestD = Integer.MAX_VALUE;
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int d = Math.abs(dx) + Math.abs(dz);
                if (d > REACH || d >= bestD) continue;
                CellPos c = Claims.cellAt(pos.offset(dx, 0, dz));
                UUID owner = Claims.owner(c);
                if (owner == null || owner.equals(attacker)) continue;
                if (s.state().anchorOf(c) != null || s.state().deedSerial(c) == 0) continue; // founding/outpost cells can't be taken
                best = c;
                bestD = d;
            }
        }
        return best;
    }

    /** Why the attacker can't set a camp at pos now, or null. */
    public static @Nullable String whyNot(ServerPlayer attacker, BlockPos pos) {
        if (!enabled()) return "Siege camps are switched off on this server (siegeCamps in the config).";
        var s = Claims.session();
        if (s == null) return "Siege camps only work in a Dominion world.";
        if (attacker.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) return "Siege camps only work in the overworld.";
        UUID me = attacker.getUUID();
        UUID here = Claims.owner(Claims.cellAt(pos));
        if (here != null && !here.equals(me)) return "A siege camp is pitched in the wilderness or your own land, beside the land it besieges.";
        if (s.state().map().cellsOf(me).isEmpty()) return "Found your own territory before besieging someone else's.";
        CellPos target = targetFor(pos, me);
        if (target == null) return "No one's bought land within " + REACH + " blocks. (Founding and outpost cells can't be besieged.)";
        UUID defender = Claims.owner(target);
        // A treaty grants rights, not safety: it's upheld by honour alone, so a guest may still besiege the host.
        Data d = data(attacker.level().getServer());
        Camp old = d.camps.get(me);
        // A camp removed without breaking (commands, other mods) leaves a ghost entry: clear it.
        if (old != null && attacker.level().isLoaded(old.pos)
                && !(attacker.level().getBlockEntity(old.pos) instanceof SiegeCampBlockEntity)) {
            forget(attacker.level().getServer(), me);
        }
        if (d.camps.containsKey(me)) return "You already have a siege camp at " + d.camps.get(me).pos.toShortString() + ".";
        long t = now();
        if (d.cooldown.getOrDefault(me, 0L) > t) return "Your last siege was too recent. You can lay another in " + hours(d.cooldown.get(me) - t) + ".";
        if (d.shield.getOrDefault(defender, 0L) > t) return Claims.nameOf(defender) + " was besieged recently. They can be besieged again in " + hours(d.shield.get(defender) - t) + ".";
        for (Camp c : java.util.List.copyOf(d.camps.values())) {
            if (!c.defender.equals(defender)) continue;
            if (attacker.level().isLoaded(c.pos) && !(attacker.level().getBlockEntity(c.pos) instanceof SiegeCampBlockEntity)) {
                forget(attacker.level().getServer(), c.attacker); // a ghost
                continue;
            }
            return Claims.nameOf(defender) + " is already under siege.";
        }
        return null;
    }

    static String hours(long ms) {
        long h = Math.max(1, Math.round(ms / 3_600_000.0));
        return h + (h == 1 ? " hour" : " hours");
    }

    static void start(MinecraftServer server, Camp camp) {
        Data d = data(server);
        d.camps.put(camp.attacker, camp);
        d.setDirty();
        String msg = Claims.nameOf(camp.attacker) + " has pitched a siege camp at " + camp.pos.getX() + ", " + camp.pos.getZ()
                + " against " + Claims.nameOf(camp.defender) + "'s land. Unless it's broken or starves, it takes the cell after "
                + DominionConfig.SIEGE_HOURS.getAsInt() + " hours while " + Claims.nameOf(camp.defender) + " or an ally is online.";
        tellDefenders(server, camp.defender, Component.literal(msg).withStyle(ChatFormatting.RED));
        ServerPlayer a = server.getPlayerList().getPlayer(camp.attacker);
        if (a != null) a.sendSystemMessage(Component.literal("Siege begun. The camp is provisioned for its first " + DominionConfig.SIEGE_START_MINUTES.getAsInt()
                + " minutes; after that keep food in it (right-click): it eats " + DominionConfig.SIEGE_FOOD_PER_HOUR.getAsInt()
                + " each hour of progress, and progress only counts while " + Claims.nameOf(camp.defender) + " or an ally is online. Anyone can break the camp.").withStyle(ChatFormatting.GOLD));
    }

    /** Drops a camp from the register without cooldowns (it vanished without being broken). */
    static void forget(MinecraftServer server, UUID attacker) {
        Data d = data(server);
        if (d.camps.remove(attacker) != null) d.setDirty();
    }

    /** A siege is over, won or not: both get their cooldown. */
    static void end(MinecraftServer server, UUID attacker) {
        Data d = data(server);
        Camp c = d.camps.remove(attacker);
        if (c == null) return;
        long until = now() + DominionConfig.SIEGE_COOLDOWN_HOURS.getAsInt() * 3_600_000L;
        d.cooldown.put(attacker, until);
        d.shield.put(c.defender, until);
        d.setDirty();
    }

    public static @Nullable Camp campOf(MinecraftServer server, UUID attacker) {
        return data(server).camps.get(attacker);
    }

    /** Clears an attacker's cooldown and a defender's shield (the smoke test reruns sieges). */
    public static void clearCooldowns(MinecraftServer server, UUID... who) {
        Data d = data(server);
        for (UUID u : who) {
            d.cooldown.remove(u);
            d.shield.remove(u);
        }
        d.setDirty();
    }

    /** Clears every cooldown and shield on the server (/dominion siege reset). Returns how many were cleared. */
    public static int clearAllCooldowns(MinecraftServer server) {
        Data d = data(server);
        int n = d.cooldown.size() + d.shield.size();
        d.cooldown.clear();
        d.shield.clear();
        d.setDirty();
        return n;
    }

    /** Every camp standing now. */
    public static java.util.Collection<Camp> camps(MinecraftServer server) {
        return java.util.List.copyOf(data(server).camps.values());
    }

    /** Is the defender, or anyone they've granted an Alliance treaty, online? Sieges only advance then. */
    static boolean defendersOnline(MinecraftServer server, UUID defender) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(defender)) return true;
            if (io.github.alexlacy.dominion.claims.Treaties.tier(defender, p.getUUID()) == io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE) return true;
        }
        return false;
    }

    static void tellDefenders(MinecraftServer server, UUID defender, Component msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(defender)
                    || io.github.alexlacy.dominion.claims.Treaties.tier(defender, p.getUUID()) == io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE) {
                p.sendSystemMessage(msg);
            }
        }
    }

    /** A defender logs in while under siege: remind them where the camp is. */
    public static void onLogin(ServerPlayer p) {
        if (!enabled()) return;
        for (Camp c : data(p.level().getServer()).camps.values()) {
            if (c.defender.equals(p.getUUID())) {
                p.sendSystemMessage(Component.literal(Claims.nameOf(c.attacker) + "'s siege camp stands at " + c.pos.getX() + ", " + c.pos.getZ()
                        + ". While you're online it gains ground. Break it to end the siege.").withStyle(ChatFormatting.RED));
            }
        }
    }
}
