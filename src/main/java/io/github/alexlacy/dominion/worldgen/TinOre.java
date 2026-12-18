package io.github.alexlacy.dominion.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * Tin comes from another mod (Dominion Helper, or any tin mod), so Dominion finds its ore blocks rather than naming
 * them: blocks tagged {@code c:ores/tin}, the one also in {@code c:ores_in_ground/stone} for stone and in
 * {@code c:ores_in_ground/deepslate} for deepslate; failing that, Dominion Helper's ids.
 *
 * <p>Dev stand-in, until Dominion Helper exists: with {@code -Ddominion.devTin=true}, or a smoke server with a
 * {@code dominion-dev-tin} file in its folder (the 4-player smoke world), a sponge is the stone ore and a wet sponge
 * the deepslate one. Nothing underground is sponge, so the vein shows.
 */
public final class TinOre {
    private TinOre() {}

    public static final TagKey<Block> ORES_TIN = tag("c:ores/tin");
    public static final TagKey<Block> IN_STONE = tag("c:ores_in_ground/stone");
    public static final TagKey<Block> IN_DEEPSLATE = tag("c:ores_in_ground/deepslate");
    public static final Identifier HELPER_ORE = Identifier.parse("dominionhelper:tin_ore");
    public static final Identifier HELPER_DEEPSLATE_ORE = Identifier.parse("dominionhelper:deepslate_tin_ore");

    private static volatile Block @Nullable [] cached;

    private static TagKey<Block> tag(String id) {
        return TagKey.create(Registries.BLOCK, Identifier.parse(id));
    }

    /** The dev stand-in is on (smoke worlds only). */
    public static boolean devStandIn() {
        return Boolean.getBoolean("dominion.devTin")
                || (Boolean.getBoolean("dominion.smoke") && java.nio.file.Files.exists(java.nio.file.Path.of("dominion-dev-tin")));
    }

    /** Is a tin mod installed? Then a new world gets a tin vein (unless switched off). */
    public static boolean present() {
        return findBlocks() != null;
    }

    /**
     * The stone and deepslate tin ores, or null with no tin mod. Remembered once found, since a vein places one per
     * ore block; tags aren't always bound yet when a world's settings are first read, so a miss is looked up again.
     */
    public static Block @Nullable [] blocks() {
        Block[] c = cached;
        if (c != null) return c;
        c = findBlocks();
        if (c != null) cached = c;
        return c;
    }

    private static Block @Nullable [] findBlocks() {
        if (devStandIn()) return new Block[] {Blocks.SPONGE, Blocks.WET_SPONGE};
        Block stone = null, deep = null, any = null;
        try {
            for (Holder<Block> h : BuiltInRegistries.BLOCK.getTagOrEmpty(ORES_TIN)) {
                Block b = h.value();
                if (any == null) any = b;
                if (stone == null && h.is(IN_STONE)) stone = b;
                if (deep == null && h.is(IN_DEEPSLATE)) deep = b;
            }
        } catch (RuntimeException e) {
            // Tags not bound yet: fall back to the ids.
        }
        if (stone == null) stone = byId(HELPER_ORE);
        if (deep == null) deep = byId(HELPER_DEEPSLATE_ORE);
        if (stone == null) stone = any;
        if (stone == null) {
            // Tags unbound and no Dominion Helper: another tin mod's blocks by their usual names.
            for (var e : BuiltInRegistries.BLOCK.entrySet()) {
                String path = e.getKey().identifier().getPath();
                if (stone == null && path.equals("tin_ore")) stone = e.getValue();
                if (deep == null && path.equals("deepslate_tin_ore")) deep = e.getValue();
            }
        }
        if (stone == null) return null;
        return new Block[] {stone, deep != null ? deep : stone};
    }

    private static @Nullable Block byId(Identifier id) {
        return BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.getValue(id) : null;
    }
}
