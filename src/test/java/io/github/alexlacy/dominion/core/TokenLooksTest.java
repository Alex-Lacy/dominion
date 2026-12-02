package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Every token has a look, true to its base, and no two tokens of the same base look alike. */
class TokenLooksTest {
    static TokenLooks looks() throws Exception {
        return TokenLooks.parse(Files.readString(Path.of("src/main/resources/assets/dominion/token_looks.txt")));
    }

    @Test
    void everyTokenHasALookOnItsOwnBase() throws Exception {
        TokenLooks l = looks();
        assertEquals(List.of(), l.problems());
        TokenMobs t = TokenMobsTest.table();
        Set<String> ids = new HashSet<>();
        for (var tok : t.tokens()) {
            ids.add(tok.id());
            var look = l.looks().get(tok.id());
            assertTrue(look != null, tok.id() + " has no look");
            assertEquals(tok.base(), look.base(), tok.id() + " base");
            Set<String> groups = new HashSet<>(TokenLooks.groups(look.base()));
            if (look.base().equals("drowned")) groups.addAll(TokenLooks.groups("drowned_outer"));
            if (look.base().equals("stray") || look.base().equals("bogged")) groups.addAll(TokenLooks.groups(look.base() + "_outer"));
            for (var op : look.ops()) assertTrue(groups.contains(op.group()), tok.id() + ": no group " + op.group());
            for (var sp : look.speckles()) {
                assertTrue(groups.contains(sp.group()), tok.id() + ": no group " + sp.group());
                assertTrue(sp.perMille() > 0 && sp.perMille() <= 150, tok.id() + ": speckles are a detail, not a repaint");
            }
        }
        assertEquals(ids, l.looks().keySet(), "a look for a token that doesn't exist");
    }

    /** The colour a look gives its main group, at mid brightness (tints judged on the base's usual colour). */
    static int[] main(TokenLooks.Look look) {
        String g = switch (look.base()) {
            case "skeleton", "stray" -> "bone";
            case "zombie", "husk", "drowned" -> "skin";
            default -> "body";
        };
        Map<String, int[]> skin = Map.of("stray", new int[] {150, 165, 170}, "skeleton", new int[] {190, 190, 190},
                "bogged", new int[] {150, 160, 120});
        for (var op : look.ops()) {
            if (!op.group().equals(g)) continue;
            if (op.tint()) {
                int c = op.colours()[0];
                int[] s = skin.getOrDefault(look.base(), new int[] {128, 128, 128});
                return new int[] {s[0] * ((c >> 16) & 0xff) / 255, s[1] * ((c >> 8) & 0xff) / 255, s[2] * (c & 0xff) / 255};
            }
            int c = op.colours()[op.colours().length / 2];
            if (op.colours().length % 2 == 0) {
                int a = op.colours()[op.colours().length / 2 - 1];
                return new int[] {(((a >> 16) & 0xff) + ((c >> 16) & 0xff)) / 2, (((a >> 8) & 0xff) + ((c >> 8) & 0xff)) / 2, ((a & 0xff) + (c & 0xff)) / 2};
            }
            return new int[] {(c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff};
        }
        throw new AssertionError(look.id() + " doesn't recolour its " + g);
    }

    @Test
    void tokensOfOneBaseAreEasyToTellApart() throws Exception {
        List<TokenLooks.Look> all = new ArrayList<>(looks().looks().values());
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                var a = all.get(i);
                var b = all.get(j);
                if (!a.base().equals(b.base())) continue;
                int[] x = main(a), y = main(b);
                double d = Math.sqrt(Math.pow(x[0] - y[0], 2) + Math.pow(x[1] - y[1], 2) + Math.pow(x[2] - y[2], 2));
                assertTrue(d >= 30, a.id() + " and " + b.id() + " look alike (" + Math.round(d) + ")");
            }
        }
    }

    @Test
    void recolourKeepsShadingAndClearPixels() {
        var look = TokenLooks.parse("look t creeper body=ramp:000000,ffffff speckle=body:ff0000:1000").looks().get("t");
        int[] px = {0, 0xff00a000, 0xff00ff00, 0xff000000};
        int[] out = TokenLooks.recolour("creeper", px, 2, 2, look);
        assertEquals(0, out[0], "clear stays clear");
        assertEquals(0xffff0000, out[1], "speckled");
        assertEquals(0xff000000, out[3], "the face isn't in the body group");
        var noSpeckle = TokenLooks.parse("look t creeper body=ramp:000000,ffffff").looks().get("t");
        out = TokenLooks.recolour("creeper", px, 2, 2, noSpeckle);
        assertEquals(0xff000000, out[1], "darkest body pixel takes the dark end");
        assertEquals(0xffffffff, out[2], "lightest takes the light end");
    }

    @Test
    void eyesGlowInTheColourOfTheClimate() {
        assertEquals(0x80d8ff, TokenLooks.eyeColour("minecraft:snowy_plains"));
        assertEquals(0x80d8ff, TokenLooks.eyeColour("minecraft:jagged_peaks"));
        assertEquals(0x40ffd0, TokenLooks.eyeColour("minecraft:frozen_ocean"));
        assertEquals(0xffa030, TokenLooks.eyeColour("minecraft:wooded_badlands"));
        assertEquals(0xc8ff50, TokenLooks.eyeColour("minecraft:dark_forest"));
        for (String base : List.of("zombie", "husk", "drowned", "skeleton", "stray", "bogged", "creeper")) {
            int[] at = TokenLooks.eyePixels(base);
            assertTrue(at.length >= 6 && at.length % 2 == 0, base);
            for (int i = 2; i < at.length; i += 2) assertTrue(at[i] < at[0] && at[i + 1] < at[1], base + ": an eye off its texture");
        }
        assertNull(TokenLooks.eyePixels("spider"), "spiders keep vanilla's glowing eyes");
    }
}
