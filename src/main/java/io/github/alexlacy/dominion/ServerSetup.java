package io.github.alexlacy.dominion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated-server setup with nothing to copy: on a server whose world doesn't exist yet, Dominion makes the new
 * world a Dominion world (level-type in server.properties). On the very first start, before any world settings
 * exist, it writes config/dominion-worldgen.toml and stops, so the admin can set players, ore and the rest; the next
 * start builds the world from that file. An existing world (including a copied single-player world) is left alone.
 */
public final class ServerSetup {
    private ServerSetup() {}

    public static final String LEVEL_TYPE = "dominion\\:supercontinent";

    /** Real dedicated servers only: not the game-test server or the CI world smoke run. */
    public static boolean applies(boolean dedicated) {
        return dedicated && System.getProperty("neoforge.enabledGameTestNamespaces") == null
                && !Boolean.getBoolean("dominion.smoke") && !Boolean.getBoolean("dominion.noServerSetup");
    }

    /** Written when the server has stopped once for the admin to check the settings, so it only stops the once. */
    static Path marker(Path gameDir) {
        return gameDir.resolve("config").resolve("dominion-server-setup.txt");
    }

    /**
     * True if Dominion hasn't yet stopped this server for its settings. (Not "the settings file is missing": a
     * server folder reused from an earlier test already has one, and must still stop before a new world.)
     */
    public static boolean firstStart(Path gameDir) {
        return !Files.exists(marker(gameDir));
    }

    /** After it's registered. Returns true if the server should stop now so the admin can edit the settings. */
    public static boolean prepare(Path gameDir, boolean firstStart) {
        try {
            Path cfg = gameDir.resolve("config").resolve("dominion-worldgen.toml");
            if (Files.exists(cfg) && Files.readString(cfg, StandardCharsets.UTF_8).matches("(?s).*\\bdominionOnNewServers\\s*=\\s*false.*")) return false;
            Path props = gameDir.resolve("server.properties");
            List<String> lines = Files.exists(props) ? new ArrayList<>(Files.readAllLines(props, StandardCharsets.ISO_8859_1)) : new ArrayList<>();
            String levelName = "world";
            for (String l : lines) if (l.startsWith("level-name=") && l.length() > 11) levelName = l.substring(11).strip();
            if (Files.exists(gameDir.resolve(levelName).resolve("level.dat"))) return false; // a world is already there: leave it
            boolean changed = false, found = false;
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i);
                if (!l.startsWith("level-type=")) continue;
                found = true;
                String v = l.substring(11).strip().toLowerCase(java.util.Locale.ROOT).replace("\\", "");
                if (v.isEmpty() || v.equals("normal") || v.equals("default") || v.equals("minecraft:normal")) {
                    lines.set(i, "level-type=" + LEVEL_TYPE);
                    changed = true;
                }
            }
            if (!found) {
                lines.add("level-type=" + LEVEL_TYPE);
                changed = true;
            }
            if (changed) {
                Files.write(props, lines, StandardCharsets.ISO_8859_1);
                Dominion.LOGGER.info("Dominion: set level-type={} in server.properties for the new world", LEVEL_TYPE);
            }
            if (!firstStart) return false;
            Files.createDirectories(cfg.getParent());
            Files.writeString(marker(gameDir), "Dominion stopped this server once, before its first world, so the settings in\n"
                    + "dominion-worldgen.toml could be checked. Delete this file to have it stop again before the next new world.\n", StandardCharsets.UTF_8);
            if (!Files.exists(cfg)) {
                Files.createDirectories(cfg.getParent());
                Files.writeString(cfg, "# Dominion world settings for new worlds. See the README for every setting.\n"
                        + "players = 4\nworldSize = 1.0\noreAmount = 1.0\nveinSize = 1.0\nveinCount = 1.0\n", StandardCharsets.UTF_8);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Dominion.LOGGER.warn("Dominion server setup skipped: {}", e.toString());
            return false;
        }
    }

    public static void stopForSettings(Path gameDir) {
        String msg = """

                ==================================================================
                 Dominion: first start. Your world settings are in
                   %s
                 Set players (and ore, world size and the rest if you like), then
                 start the server again: it builds the Dominion world from them.
                 server.properties is already set to a Dominion world.
                 (dominionOnNewServers = false in that file turns this off.)
                ==================================================================
                """.formatted(gameDir.resolve("config").resolve("dominion-worldgen.toml").toAbsolutePath());
        Dominion.LOGGER.warn(msg);
        System.out.println(msg);
        System.out.flush();
        System.exit(0);
    }
}
