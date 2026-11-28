package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The biome token mob table (data/dominion/token_mobs/token_mobs.txt). Pure Java so the balance is unit-tested. */
public final class TokenMobs {
    public static final Set<String> BASES = Set.of("zombie", "husk", "drowned", "skeleton", "stray", "bogged", "spider", "creeper");

    /** An effect: id, level (1 = I) and, for hit effects, seconds. */
    public record Effect(String id, int level, int seconds) {
        public int amplifier() { return level - 1; }
    }

    /**
     * from: the base mob whose natural spawns it replaces (usually its own base; a Peak Stray stands in for
     * skeletons, since strays don't spawn on jagged peaks). drops: an item that replaces its base mob's bones.
     */
    public record Token(String id, String biome, String base, int tint, double hp, double speed, double damage,
                        double armor, double knockback, double scale, Effect spawn, Effect hit, String from, String drops) {}

    private final List<Token> tokens;
    private final List<String> problems;

    private TokenMobs(List<Token> tokens, List<String> problems) {
        this.tokens = List.copyOf(tokens);
        this.problems = List.copyOf(problems);
    }

    public List<Token> tokens() { return tokens; }

    public List<String> problems() { return problems; }

    public Map<String, Token> byBiome() {
        Map<String, Token> m = new LinkedHashMap<>();
        for (Token t : tokens) m.put(t.biome(), t);
        return m;
    }

    public static TokenMobs parse(String text) {
        List<Token> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\n")) {
            n++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\s+");
            if (!f[0].equals("token") || f.length < 5) {
                problems.add("line " + n + ": expected 'token <id> <biome> <base> <tint> ...'");
                continue;
            }
            try {
                double hp = 1, speed = 1, damage = 1, armor = 0, kb = 0, scale = 1;
                Effect spawn = null, hit = null;
                String from = f[3], drops = null;
                for (int i = 5; i < f.length; i++) {
                    String[] kv = f[i].split("=", 2);
                    if (kv.length != 2) throw new IllegalArgumentException("bad setting " + f[i]);
                    switch (kv[0]) {
                        case "hp" -> hp = Double.parseDouble(kv[1]);
                        case "speed" -> speed = Double.parseDouble(kv[1]);
                        case "damage" -> damage = Double.parseDouble(kv[1]);
                        case "armor" -> armor = Double.parseDouble(kv[1]);
                        case "knockback" -> kb = Double.parseDouble(kv[1]);
                        case "scale" -> scale = Double.parseDouble(kv[1]);
                        case "spawn" -> spawn = effect(kv[1], false);
                        case "hit" -> hit = effect(kv[1], true);
                        case "from" -> from = kv[1];
                        case "drops" -> drops = kv[1].contains(":") ? kv[1] : "minecraft:" + kv[1];
                        default -> throw new IllegalArgumentException("unknown setting " + kv[0]);
                    }
                }
                if (!BASES.contains(f[3])) throw new IllegalArgumentException("unknown base " + f[3]);
                if (!BASES.contains(from)) throw new IllegalArgumentException("unknown from " + from);
                if (!f[1].matches("[a-z0-9_]+")) throw new IllegalArgumentException("bad id " + f[1]);
                String biome = f[2].contains(":") ? f[2] : "minecraft:" + f[2];
                out.add(new Token(f[1], biome, f[3], Integer.parseInt(f[4], 16), hp, speed, damage, armor, kb, scale, spawn, hit, from, drops));
            } catch (RuntimeException e) {
                problems.add("line " + n + ": " + e.getMessage());
            }
        }
        return new TokenMobs(out, problems);
    }

    private static Effect effect(String s, boolean timed) {
        String[] p = s.split(":");
        // Effect ids may be namespaced: minecraft:poison:1:3
        int k = p.length - (timed ? 2 : 1);
        if (k < 1) throw new IllegalArgumentException("bad effect " + s);
        String id = String.join(":", java.util.Arrays.copyOfRange(p, 0, k));
        if (!id.contains(":")) id = "minecraft:" + id;
        return new Effect(id, Integer.parseInt(p[k]), timed ? Integer.parseInt(p[k + 1]) : 0);
    }
}
