package io.github.alexlacy.dominion.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.TokenLooks;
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

    /** Token id to its texture, and (drowned) to its outer layer's. */
    private static final Map<String, Identifier> BODY = new ConcurrentHashMap<>(), OUTER = new ConcurrentHashMap<>();

    private static final Map<String, String> VANILLA = Map.of(
            "zombie", "textures/entity/zombie/zombie.png", "husk", "textures/entity/zombie/husk.png",
            "drowned", "textures/entity/zombie/drowned.png", "drowned_outer", "textures/entity/zombie/drowned_outer_layer.png",
            "skeleton", "textures/entity/skeleton/skeleton.png", "stray", "textures/entity/skeleton/stray.png",
            "bogged", "textures/entity/skeleton/bogged.png", "spider", "textures/entity/spider/spider.png",
            "creeper", "textures/entity/creeper/creeper.png");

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
            if (look.base().equals("drowned")) {
                Identifier outer = make(resources, look, "drowned_outer", "token/" + look.id() + "_outer");
                if (outer != null) OUTER.put(look.id(), outer);
                else OUTER.remove(look.id());
            }
        }
        Dominion.LOGGER.info("Made {} token mob textures", made);
    }

    private static Identifier make(ResourceManager resources, TokenLooks.Look look, String base, String path) {
        String src = VANILLA.get(base);
        if (src == null) return null;
        try (InputStream in = resources.open(Identifier.withDefaultNamespace(src)); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getPixel(x, y);
            int[] out = TokenLooks.recolour(base, px, w, h, look);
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
