package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InfoPagesTest {
    @Test
    void pagesCoverDominionItemsCropsAnimalsAndTokens() throws Exception {
        Path res = Path.of("src/main/resources/data/dominion");
        Scarcity s = Scarcity.parse(Files.readString(res.resolve("economy/scarcity.txt")));
        TokenMobs t = TokenMobs.parse(Files.readString(res.resolve("token_mobs/token_mobs.txt")));
        Map<String, List<String>> pages = InfoPages.build(s, t);
        for (String id : List.of("dominion:founding_stone", "dominion:claim_table", "dominion:outpost_stone", "dominion:land_deed")) {
            assertTrue(pages.containsKey(id), id);
        }
        assertTrue(pages.get("minecraft:wheat_seeds").get(0).contains("temperate lands, boreal lands and arid lands"), pages.get("minecraft:wheat_seeds").toString());
        assertTrue(pages.get("minecraft:cow_spawn_egg").get(0).contains("cows only breed in"));
        assertTrue(pages.get("minecraft:mooshroom_spawn_egg").get(0).contains("mooshrooms only breed in mushroom fields"));
        for (TokenMobs.Token tok : t.tokens()) assertTrue(pages.containsKey("dominion:" + tok.id() + "_spawn_egg"), tok.id());
    }

    @Test
    void homesReadAsAList() {
        assertTrue(InfoPages.homes(List.of("band:wet")).equals("wet lands"));
        assertTrue(InfoPages.homes(List.of("band:arid", "minecraft:dark_forest", "band:frozen")).equals("arid lands, dark forest and frozen lands"));
    }
}
