package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** One token per biome that spawns monsters, and every token a little harder, never a wall. */
class TokenMobsTest {
    static TokenMobs table() throws Exception {
        return TokenMobs.parse(Files.readString(Path.of("src/main/resources/data/dominion/token_mobs/token_mobs.txt")));
    }

    @Test
    void everyMonsterBiomeHasExactlyOneToken() throws Exception {
        TokenMobs t = table();
        assertEquals(java.util.List.of(), t.problems());
        Economy economy = Economy.parse(Files.readString(Path.of("src/main/resources/data/dominion/economy/economy.txt")));
        Set<String> expected = new HashSet<>(economy.biomes().keySet());
        expected.remove("minecraft:mushroom_fields"); // no monsters spawn there
        Set<String> seen = new HashSet<>(), ids = new HashSet<>();
        for (var tok : t.tokens()) {
            assertTrue(ids.add(tok.id()), "duplicate id " + tok.id());
            if (tok.natural()) assertTrue(seen.add(tok.biome()), "two tokens for " + tok.biome());
        }
        assertEquals(expected, seen);
    }

    @Test
    void tokensAreHarderButNotWalls() throws Exception {
        for (var tok : table().tokens()) {
            String w = tok.id();
            // Glass cannons (the Gale Creeper, the Gravel Zombie) trade health for speed or damage.
            assertTrue(tok.hp() >= 0.5 && tok.hp() <= 1.8, w + " hp");
            assertTrue(tok.speed() >= 0.8 && tok.speed() <= 1.7, w + " speed");
            assertTrue(tok.damage() >= 0.6 && tok.damage() <= 1.6, w + " damage");
            assertTrue(tok.armor() >= 0 && tok.armor() <= 8, w + " armor");
            assertTrue(tok.knockback() >= 0 && tok.knockback() <= 1, w + " knockback");
            assertTrue(tok.scale() >= 0.5 && tok.scale() <= 1.3, w + " scale"); // the Dust Spider is half size
            if (!tok.base().equals("spider")) assertTrue(tok.scale() * 1.99 <= 2.0 || tok.base().equals("creeper") && tok.scale() * 1.7 <= 2.0, w + " must fit a 2-block doorway");
            if (tok.hit() != null) assertTrue(tok.hit().seconds() <= 6 && tok.hit().level() <= 2, w + " hit effect");
            // Each one is at least a bit tougher than its base: some stat or effect is up.
            if (tok.fuse() > 0) assertTrue(tok.fuse() >= 15, w + " fuse leaves time to react");
            if (!tok.natural()) continue; // a split-off spawn may be weaker
            boolean harder = tok.aftershock() > 0 || tok.hp() > 1 || tok.damage() > 1 || tok.armor() > 0 || tok.speed() > 1 || tok.spawn() != null || tok.hit() != null;
            assertTrue(harder, w + " is no harder than its base");
            // Undead ignore regeneration and poison, so a lasting one would do nothing.
            if (tok.spawn() != null && Set.of("zombie", "husk", "drowned", "skeleton", "stray", "bogged").contains(tok.base())) {
                assertTrue(!tok.spawn().id().endsWith("regeneration") && !tok.spawn().id().endsWith("poison"), w + ": undead ignore " + tok.spawn().id());
            }
        }
    }

    @Test
    void splitTokensSpawnOnlyFromTheirParent() throws Exception {
        TokenMobs t = table();
        var gravel = t.tokens().stream().filter(x -> x.id().equals("gravel_zombie")).findFirst().orElseThrow();
        assertEquals("flint_zombie", gravel.split());
        var flint = t.tokens().stream().filter(x -> x.id().equals("flint_zombie")).findFirst().orElseThrow();
        assertTrue(!flint.natural() && flint.baby() && flint.hp() < 1);
        assertTrue(!t.byBiome().containsValue(flint), "never spawns on its own");
    }
}
