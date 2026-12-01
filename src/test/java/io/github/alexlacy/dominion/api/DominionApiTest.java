package io.github.alexlacy.dominion.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pins DominionApi: Dark Torch (and later Wrought) call these methods by name, so changing one silently breaks them.
 * If this fails, either undo the change or bump DominionApi.VERSION, update the list, and update the other mods.
 */
class DominionApiTest {
    private static final List<String> V1 = List.of(
            "allied(java.util.UUID,java.util.UUID) -> boolean",
            "isClaimed(net.minecraft.world.level.LevelAccessor,net.minecraft.core.BlockPos) -> boolean",
            "mayAffect(net.minecraft.world.level.LevelReader,net.minecraft.core.BlockPos,net.minecraft.core.BlockPos) -> boolean",
            "mayBreak(net.minecraft.world.level.LevelAccessor,net.minecraft.core.BlockPos,java.util.UUID) -> boolean",
            "ownerAt(net.minecraft.world.level.LevelAccessor,net.minecraft.core.BlockPos) -> java.util.Optional",
            "rulesApply(net.minecraft.world.level.LevelAccessor) -> boolean");

    @Test
    void apiIsUnchanged() throws Exception {
        Class<?> api = Class.forName("io.github.alexlacy.dominion.api.DominionApi", false, getClass().getClassLoader());
        List<String> methods = Arrays.stream(api.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()))
                .map(DominionApiTest::signature).sorted().toList();
        assertEquals(V1, methods, "DominionApi changed: bump VERSION and update Dark Torch, or undo the change");
        assertEquals(1, api.getField("VERSION").getInt(null));
    }

    private static String signature(Method m) {
        return m.getName() + "(" + String.join(",", Arrays.stream(m.getParameterTypes()).map(Class::getName).toList()) + ") -> " + m.getReturnType().getName();
    }
}
