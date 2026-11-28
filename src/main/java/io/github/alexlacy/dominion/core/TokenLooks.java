package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How each token mob looks (assets/dominion/token_looks.txt): its base mob's vanilla texture recoloured group by
 * group. Pure Java so it's unit-tested; tools/token_looks.py does the same for contact sheets.
 */
public final class TokenLooks {
    /** One group's recolour: a ramp (dark to light, by brightness within the group) or a tint (multiply). */
    public record Op(String group, boolean tint, int[] colours) {}

    public record Speckle(String group, int rgb, int perMille) {}

    public record Look(String id, String base, List<Op> ops, List<Speckle> speckles) {}

    private final Map<String, Look> looks;
    private final List<String> problems;

    private TokenLooks(Map<String, Look> looks, List<String> problems) {
        this.looks = Map.copyOf(looks);
        this.problems = List.copyOf(problems);
    }

    public Map<String, Look> looks() { return looks; }

    public List<String> problems() { return problems; }

    public static TokenLooks parse(String text) {
        Map<String, Look> out = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\n")) {
            n++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\s+");
            try {
                if (!f[0].equals("look") || f.length < 4) throw new IllegalArgumentException("expected 'look <id> <base> <group>=...'");
                List<Op> ops = new ArrayList<>();
                List<Speckle> speckles = new ArrayList<>();
                for (int i = 3; i < f.length; i++) {
                    String[] kv = f[i].split("=", 2);
                    if (kv.length != 2) throw new IllegalArgumentException("bad setting " + f[i]);
                    if (kv[0].equals("speckle")) {
                        String[] p = kv[1].split(":");
                        if (p.length != 3) throw new IllegalArgumentException("speckle is <group>:<rrggbb>:<per mille>");
                        speckles.add(new Speckle(p[0], Integer.parseInt(p[1], 16), Integer.parseInt(p[2])));
                        continue;
                    }
                    String[] op = kv[1].split(":", 2);
                    if (op.length != 2 || !(op[0].equals("ramp") || op[0].equals("tint"))) throw new IllegalArgumentException("bad recolour " + f[i]);
                    String[] cs = op[1].split(",");
                    int[] colours = new int[cs.length];
                    for (int k = 0; k < cs.length; k++) colours[k] = Integer.parseInt(cs[k], 16);
                    boolean tint = op[0].equals("tint");
                    if (tint ? colours.length != 1 : colours.length < 2) throw new IllegalArgumentException("a ramp needs 2 or more colours, a tint 1");
                    ops.add(new Op(kv[0], tint, colours));
                }
                out.put(f[1], new Look(f[1], f[2], List.copyOf(ops), List.copyOf(speckles)));
            } catch (RuntimeException e) {
                problems.add("line " + n + ": " + e.getMessage());
            }
        }
        return new TokenLooks(out, problems);
    }

    /** The groups a base's texture is split into ("drowned_outer" is the drowned's outer layer). */
    public static List<String> groups(String base) {
        return switch (base) {
            case "zombie" -> List.of("skin", "shirt", "pants", "dark");
            case "husk" -> List.of("skin", "wrap", "dark");
            case "drowned" -> List.of("skin", "glow");
            case "drowned_outer" -> List.of("skin", "cloth", "weed");
            case "skeleton", "stray" -> List.of("bone", "dark");
            case "spider" -> List.of("body", "eyes");
            case "creeper" -> List.of("body", "face");
            default -> List.of("body");
        };
    }

    /** Which group a vanilla pixel belongs to, by hue, saturation and value (as Python's colorsys works them out). */
    public static String group(String base, int r, int g, int b) {
        double rf = r / 255.0, gf = g / 255.0, bf = b / 255.0;
        double max = Math.max(rf, Math.max(gf, bf)), min = Math.min(rf, Math.min(gf, bf));
        double v = max, s = max == 0 ? 0 : (max - min) / max, h = 0;
        if (max != min) {
            double d = max - min, rc = (max - rf) / d, gc = (max - gf) / d, bc = (max - bf) / d;
            if (rf == max) h = bc - gc;
            else if (gf == max) h = 2.0 + rc - bc;
            else h = 4.0 + gc - rc;
            h = (h / 6.0) % 1.0;
            if (h < 0) h += 1.0;
        }
        h *= 360;
        return switch (base) {
            case "zombie" -> s < 0.12 ? "dark" : h >= 160 && h <= 200 ? "shirt" : h >= 215 && h <= 275 ? "pants" : "skin";
            case "husk" -> s < 0.1 ? "dark" : v >= 0.45 ? "skin" : "wrap";
            case "drowned_outer" -> h >= 15 && h <= 40 ? "cloth" : h >= 85 && h <= 145 && s > 0.4 ? "weed" : "skin";
            case "drowned" -> s > 0.5 || v > 0.85 ? "glow" : "skin";
            case "skeleton" -> v >= 0.45 ? "bone" : "dark";
            case "stray" -> v >= 0.35 ? "bone" : "dark";
            case "spider" -> r > 2 * g && r > 40 ? "eyes" : "body";
            case "creeper" -> v >= 0.15 ? "body" : "face";
            default -> "body";
        };
    }

    private static double lum(int r, int g, int b) {
        return 0.299 * r + 0.587 * g + 0.114 * b;
    }

    /**
     * Recolours ARGB pixels (w x h, row by row) for a look; base is the texture's base ("drowned_outer" for the
     * drowned's outer layer). Returns a new array; fully clear pixels stay clear.
     */
    public static int[] recolour(String base, int[] argb, int w, int h, Look look) {
        int[] out = argb.clone();
        String[] grp = new String[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int a = argb[i] >>> 24;
            if (a == 0) continue;
            grp[i] = group(base, (argb[i] >> 16) & 0xff, (argb[i] >> 8) & 0xff, argb[i] & 0xff);
        }
        for (Op op : look.ops()) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (int i = 0; i < argb.length; i++) {
                if (!op.group().equals(grp[i])) continue;
                double l = lum((argb[i] >> 16) & 0xff, (argb[i] >> 8) & 0xff, argb[i] & 0xff);
                lo = Math.min(lo, l);
                hi = Math.max(hi, l);
            }
            for (int i = 0; i < argb.length; i++) {
                if (!op.group().equals(grp[i])) continue;
                int a = argb[i] >>> 24, r = (argb[i] >> 16) & 0xff, g = (argb[i] >> 8) & 0xff, b = argb[i] & 0xff;
                if (op.tint()) {
                    int c = op.colours()[0];
                    out[i] = a << 24 | (r * ((c >> 16) & 0xff) / 255) << 16 | (g * ((c >> 8) & 0xff) / 255) << 8 | (b * (c & 0xff) / 255);
                } else {
                    int[] stops = op.colours();
                    double t = hi == lo ? 0.5 : (lum(r, g, b) - lo) / (hi - lo);
                    double f = t * (stops.length - 1);
                    int k = Math.min((int) f, stops.length - 2);
                    double u = f - k;
                    int c0 = stops[k], c1 = stops[k + 1];
                    int nr = (int) Math.round(((c0 >> 16) & 0xff) + (((c1 >> 16) & 0xff) - ((c0 >> 16) & 0xff)) * u);
                    int ng = (int) Math.round(((c0 >> 8) & 0xff) + (((c1 >> 8) & 0xff) - ((c0 >> 8) & 0xff)) * u);
                    int nb = (int) Math.round((c0 & 0xff) + ((c1 & 0xff) - (c0 & 0xff)) * u);
                    out[i] = a << 24 | nr << 16 | ng << 8 | nb;
                }
            }
        }
        int seed = look.id().hashCode();
        for (int n = 0; n < look.speckles().size(); n++) {
            Speckle sp = look.speckles().get(n);
            for (int i = 0; i < argb.length; i++) {
                if (!sp.group().equals(grp[i])) continue;
                int x = i % w, y = i / w;
                int hsh = ((x * 73856093) ^ (y * 19349663) ^ ((seed + n * 7919) * 83492791)) & 0x7fffffff;
                hsh = ((hsh ^ (hsh >> 13)) * 1274126177) & 0x7fffffff;
                if (hsh % 1000 < sp.perMille()) out[i] = (out[i] & 0xff000000) | sp.rgb();
            }
        }
        return out;
    }
}
