package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Every token mob's spawn egg has an item model and a name, so none shows up as a purple cube or a raw key, and the
 * dominion:token_mobs tag lists them all.
 */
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
            // Each egg is drawn in its token's own colours (tools/gen-item-art.py), not the base mob's vanilla egg.
            assertTrue(Files.readString(model).contains("dominion:item/" + t.id() + "_spawn_egg"), "egg model for " + t.id());
            assertTrue(Files.exists(RES.resolve("assets/dominion/models/item/" + t.id() + "_spawn_egg.json")), "egg item model for " + t.id());
            assertTrue(Files.exists(RES.resolve("assets/dominion/textures/item/spawn_egg/" + t.id() + ".png")), "egg texture for " + t.id());
            assertTrue(lang.contains("\"item.dominion." + t.id() + "_spawn_egg\""), "egg name for " + t.id());
            assertTrue(lang.contains("\"entity.dominion." + t.id() + "\""), "mob name for " + t.id());
        }
        // The dominion:token_mobs entity tag (other mods use it, e.g. Dark Torch's drops) lists exactly the table's mobs.
        String tag = Files.readString(RES.resolve("data/dominion/tags/entity_type/token_mobs.json"));
        long listed = tag.split("\"dominion:", -1).length - 1;
        org.junit.jupiter.api.Assertions.assertEquals(table.tokens().size(), listed, "token_mobs tag size");
        for (TokenMobs.Token t : table.tokens()) assertTrue(tag.contains("\"dominion:" + t.id() + "\""), "token_mobs tag lists " + t.id());
    }
}
