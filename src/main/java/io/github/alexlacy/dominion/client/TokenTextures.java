package io.github.alexlacy.dominion.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.TokenLooks;
import io.github.alexlacy.dominion.core.TokenMobs;
import io.github.alexlacy.dominion.mobs.TokenMobRegistry;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;

/**
 * Token mob textures, made from the vanilla ones (whatever resource pack supplies them) and token_looks.txt
 * each time resources load. Nothing of vanilla's art ships in the mod. If a look can't be made, the mob
 * falls back to the old tinted vanilla texture.
 */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class TokenTextures {
    private TokenTextures() {}

    /** Token id to its texture, and (drowned, stray, bogged) to its outer layer's. */
    private static final Map<String, Identifier> BODY = new ConcurrentHashMap<>(), OUTER = new ConcurrentHashMap<>();

    // Babies (zombie kinds) have their own model and texture layout in 26.x.
    private static final Map<String, String> VANILLA = Map.ofEntries(
            Map.entry("zombie", "textures/entity/zombie/zombie.png"),
            Map.entry("husk", "textures/entity/zombie/husk.png"),
            Map.entry("drowned", "textures/entity/zombie/drowned.png"),
            Map.entry("drowned_outer", "textures/entity/zombie/drowned_outer_layer.png"),
            Map.entry("skeleton", "textures/entity/skeleton/skeleton.png"),
            Map.entry("stray", "textures/entity/skeleton/stray.png"),
            Map.entry("bogged", "textures/entity/skeleton/bogged.png"),
            Map.entry("stray_outer", "textures/entity/skeleton/stray_overlay.png"),
            Map.entry("bogged_outer", "textures/entity/skeleton/bogged_overlay.png"),
            Map.entry("spider", "textures/entity/spider/spider.png"),
            Map.entry("creeper", "textures/entity/creeper/creeper.png"),
            Map.entry("zombie_baby", "textures/entity/zombie/zombie_baby.png"),
            Map.entry("husk_baby", "textures/entity/zombie/husk_baby.png"),
            Map.entry("drowned_baby", "textures/entity/zombie/drowned_baby.png"),
            Map.entry("drowned_outer_baby", "textures/entity/zombie/drowned_outer_layer_baby.png"));
    /** Colour groups of a baby texture are read as for the grown-up. */
    private static final Map<String, String> GROUPS_AS = Map.of("zombie_baby", "zombie", "husk_baby", "husk", "drowned_baby", "drowned", "drowned_outer_baby", "drowned_outer");
    private static final Map<String, Identifier> BABY = new ConcurrentHashMap<>(), OUTER_BABY = new ConcurrentHashMap<>(), EYES = new ConcurrentHashMap<>();

    @SubscribeEvent
    static void onReloadListeners(AddClientReloadListenersEvent event) {
        event.addListener(Identifier.fromNamespaceAndPath(Dominion.MODID, "token_textures"), (ResourceManagerReloadListener) TokenTextures::rebuild);
    }

    /** The token's own texture, or null to use the vanilla one with its tint. */
    public static Identifier body(String id) {
        return BODY.get(id);
    }

    public static Identifier outer(String id) {
        return OUTER.get(id);
    }

    /** The token's own baby texture (zombie kinds), or null. */
    public static Identifier baby(String id) {
        return BABY.get(id);
    }

    /** The token's glowing eyes (everything else clear), or null. */
    public static Identifier eyes(String id) {
        return EYES.get(id);
    }

    public static Identifier outerBaby(String id) {
        return OUTER_BABY.get(id);
    }

    private static void put(Map<String, Identifier> map, String key, Identifier id) {
        if (id != null) map.put(key, id);
        else map.remove(key);
    }

    static void rebuild(ResourceManager resources) {
        TokenLooks looks;
        try (InputStream in = resources.open(Identifier.fromNamespaceAndPath(Dominion.MODID, "token_looks.txt"))) {
            looks = TokenLooks.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            Dominion.LOGGER.warn("Token mob looks unavailable, using tints: {}", e.toString());
            BODY.clear();
            OUTER.clear();
            return;
        }
        if (!looks.problems().isEmpty()) Dominion.LOGGER.warn("token_looks.txt problems: {}", looks.problems());
        int made = 0;
        for (TokenLooks.Look look : looks.looks().values()) {
            Identifier body = make(resources, look, look.base(), "token/" + look.id());
            if (body != null) {
                BODY.put(look.id(), body);
                made++;
            } else {
                BODY.remove(look.id());
            }
            if (VANILLA.containsKey(look.base() + "_baby")) put(BABY, look.id(), make(resources, look.withoutRects(), look.base() + "_baby", "token/" + look.id() + "_baby"));
            if (look.base().equals("drowned")) put(OUTER_BABY, look.id(), make(resources, look.withoutRects(), "drowned_outer_baby", "token/" + look.id() + "_outer_baby"));
            // A stray's rags and a bogged's moss are a layer of their own: recoloured too, by their "rags" and "moss" groups.
            if (look.base().equals("stray") || look.base().equals("bogged")) {
                put(OUTER, look.id(), make(resources, look.withoutRects(), look.base() + "_outer", "token/" + look.id() + "_outer"));
            }
            if (look.base().equals("drowned")) {
                Identifier outer = make(resources, look, "drowned_outer", "token/" + look.id() + "_outer");
                if (outer != null) OUTER.put(look.id(), outer);
                else OUTER.remove(look.id());
            }
        }
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.tokens()) put(EYES, t.id(), eyes(t));
        Dominion.LOGGER.info("Made {} token mob textures", made);
    }

    /** Drawn from nothing: the eye pixels in the token's climate colour, for a glow layer over the body. */
    private static Identifier eyes(TokenMobs.Token t) {
        int[] at = TokenLooks.eyePixels(t.base());
        if (at == null || t.baby()) return null;
        try {
            NativeImage made = new NativeImage(at[0], at[1], true);
            int argb = 0xFF000000 | TokenLooks.eyeColour(t.biome());
            for (int i = 2; i + 1 < at.length; i += 2) made.setPixel(at[i], at[i + 1], argb);
            String path = "token/" + t.id() + "_eyes";
            Identifier id = Identifier.fromNamespaceAndPath(Dominion.MODID, path);
            DynamicTexture tex = new DynamicTexture(() -> "Dominion " + path, made);
            tex.upload();
            Minecraft.getInstance().getTextureManager().register(id, tex);
            return id;
        } catch (Exception e) {
            Dominion.LOGGER.warn("Could not make the eyes of {}: {}", t.id(), e.toString());
            return null;
        }
    }

    private static Identifier make(ResourceManager resources, TokenLooks.Look look, String base, String path) {
        String src = VANILLA.get(base);
        if (src == null) return null;
        try (InputStream in = resources.open(Identifier.withDefaultNamespace(src)); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getPixel(x, y);
            int[] out = TokenLooks.recolour(GROUPS_AS.getOrDefault(base, base), px, w, h, look);
            NativeImage made = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) made.setPixel(x, y, out[y * w + x]);
            Identifier id = Identifier.fromNamespaceAndPath(Dominion.MODID, path);
            DynamicTexture tex = new DynamicTexture(() -> "Dominion " + path, made);
            tex.upload();
            Minecraft.getInstance().getTextureManager().register(id, tex);
            return id;
        } catch (Exception e) {
            Dominion.LOGGER.warn("Could not make the {} texture: {}", path, e.toString());
            return null;
        }
    }
}
