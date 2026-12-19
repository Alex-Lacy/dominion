package dominion.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Pins DominionApi: Dark Torch (and later Wrought) call these methods by name, so changing one silently breaks them.
 * If this fails, either undo the change or bump DominionApi.VERSION, update the list, and update the other mods.
 * Adding a method keeps the version: add it to the list.
 * (Read from the source: unit tests run without Minecraft on the classpath.)
 */
class DominionApiTest {
    private static final List<String> V1 = List.of(
            "boolean allied(UUID owner, UUID other)",
            "boolean isClaimed(LevelAccessor level, BlockPos pos)",
            "boolean mayAffect(LevelReader level, BlockPos from, BlockPos to)",
            "boolean mayBreak(LevelAccessor level, BlockPos pos, @Nullable UUID player)",
            "boolean mayUse(LevelAccessor level, BlockPos pos, Player player)",
            "Optional<UUID> ownerAt(LevelAccessor level, BlockPos pos)",
            "boolean rulesApply(LevelAccessor level)");

    @Test
    void apiIsUnchanged() throws Exception {
        String src = Files.readString(Path.of("src/main/java/dominion/api/DominionApi.java"));
        Matcher m = Pattern.compile("public static (?!final)([^=;{]+?\\))\\s*\\{").matcher(src);
        List<String> methods = new ArrayList<>();
        while (m.find()) methods.add(m.group(1).replaceAll("\\s+", " ").trim());
        methods.sort((a, b) -> a.substring(a.indexOf(' ') + 1).compareTo(b.substring(b.indexOf(' ') + 1)));
        assertEquals(V1, methods, "DominionApi changed: bump VERSION and update Dark Torch, or undo the change");
        assertTrue(src.contains("public static final int VERSION = 1;"), "API version 1");
    }
}
