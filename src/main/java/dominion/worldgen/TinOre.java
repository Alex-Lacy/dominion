package dominion.worldgen;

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
 * {@code c:ores_in_ground/deepslate} for deepslate; failing that, Dominion Helper's ids. Never by block names.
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
    /** Set once the game has bound its tags: from then on the answer is final, found or not. */
    private static volatile boolean tagsBound, settled;

    /** Listens for tags being bound, after which the tin ore lookup is done once and remembered. */
    public static void register(net.neoforged.bus.api.IEventBus gameBus) {
        gameBus.addListener((net.neoforged.neoforge.event.TagsUpdatedEvent e) -> {
            tagsBound = true;
            settled = false;
            cached = null;
        });
    }

    private static TagKey<Block> tag(String id) {
        return TagKey.create(Registries.BLOCK, Identifier.parse(id));
    }

    /** The dev stand-in is on (smoke worlds only). */
    public static boolean devStandIn() {
        return Boolean.getBoolean("dominion.devTin")
                || (Boolean.getBoolean("dominion.smoke") && java.nio.file.Files.exists(java.nio.file.Path.of("dominion-dev-tin")));
    }

    /**
     * Is a tin mod installed? Then a new world gets a tin vein (unless switched off). A dedicated server reads a
     * new world's settings before the game binds its tags, so until then the answer comes from the tag files the
     * installed mods ship ({@code data/c/tags/block/ores/tin.json} naming a block that exists).
     */
    public static boolean present() {
        if (blocks() != null) return true;
        return !tagsBound && shippedTinTag();
    }

    /**
     * The stone and deepslate tin ores, or null with no tin mod. Worked out once tags are bound and remembered,
     * found or not, since a vein asks once per ore block. Before that, only the stand-in and Dominion Helper's ids.
     */
    public static Block @Nullable [] blocks() {
        if (settled) return cached;
        Block[] c = findBlocks();
        if (tagsBound) {
            cached = c;
            settled = true;
        }
        return c;
    }

    private static Block @Nullable [] findBlocks() {
        if (devStandIn()) return new Block[] {Blocks.SPONGE, Blocks.WET_SPONGE};
        Block stone = null, deep = null, any = null;
        if (tagsBound) {
            for (Holder<Block> h : BuiltInRegistries.BLOCK.getTagOrEmpty(ORES_TIN)) {
                Block b = h.value();
                if (any == null) any = b;
                if (stone == null && h.is(IN_STONE)) stone = b;
                if (deep == null && h.is(IN_DEEPSLATE)) deep = b;
            }
        }
        if (stone == null) stone = byId(HELPER_ORE);
        if (deep == null) deep = byId(HELPER_DEEPSLATE_ORE);
        if (stone == null) stone = any;
        if (stone == null) return null;
        return new Block[] {stone, deep != null ? deep : stone};
    }

    /** Whether any installed mod ships a {@code c:ores/tin} block tag naming a block that's registered. */
    private static boolean shippedTinTag() {
        try {
            var urls = TinOre.class.getClassLoader().getResources("data/c/tags/block/ores/tin.json");
            while (urls.hasMoreElements()) {
                try (var in = urls.nextElement().openStream()) {
                    var json = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    for (var v : json.getAsJsonArray("values")) {
                        String id = v.isJsonObject() ? v.getAsJsonObject().get("id").getAsString() : v.getAsString();
                        if (!id.startsWith("#") && byId(Identifier.parse(id)) != null) return true;
                    }
                }
            }
        } catch (Exception e) {
            dominion.Dominion.LOGGER.debug("Couldn't read shipped tin tags: {}", e.toString());
        }
        return false;
    }

    private static @Nullable Block byId(Identifier id) {
        return BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.getValue(id) : null;
    }
}
