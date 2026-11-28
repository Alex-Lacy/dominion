package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Every token mob's spawn egg has an item model and a name, so none shows up as a purple cube or a raw key. */
class TokenEggAssetsTest {
    private static final Path RES = Path.of("src/main/resources");

    @Test
    void everyTokenHasAnEggModelAndName() throws Exception {
        TokenMobs table = TokenMobs.parse(Files.readString(RES.resolve("data/dominion/token_mobs/token_mobs.txt")));
        assertFalse(table.tokens().isEmpty());
        String lang = Files.readString(RES.resolve("assets/dominion/lang/en_us.json"));
        assertTrue(lang.contains("\"itemGroup.dominion\""), "creative tab title");
        for (TokenMobs.Token t : table.tokens()) {
            Path model = RES.resolve("assets/dominion/items/" + t.id() + "_spawn_egg.json");
            assertTrue(Files.exists(model), "egg model for " + t.id());
            assertTrue(Files.readString(model).contains("minecraft:item/" + t.base() + "_spawn_egg"), "egg model base for " + t.id());
            assertTrue(lang.contains("\"item.dominion." + t.id() + "_spawn_egg\""), "egg name for " + t.id());
            assertTrue(lang.contains("\"entity.dominion." + t.id() + "\""), "mob name for " + t.id());
        }
    }
}
