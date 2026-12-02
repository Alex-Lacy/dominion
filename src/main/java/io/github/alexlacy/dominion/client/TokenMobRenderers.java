package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.TokenMobs;
import io.github.alexlacy.dominion.mobs.TokenMobRegistry;
import net.minecraft.client.renderer.entity.BoggedRenderer;
import net.minecraft.client.renderer.entity.CreeperRenderer;
import net.minecraft.client.renderer.entity.DrownedRenderer;
import net.minecraft.client.renderer.entity.HuskRenderer;
import net.minecraft.client.renderer.entity.SkeletonRenderer;
import net.minecraft.client.renderer.entity.SpiderRenderer;
import net.minecraft.client.renderer.entity.StrayRenderer;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.client.renderer.entity.state.BoggedRenderState;
import net.minecraft.client.renderer.entity.state.CreeperRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.SkeletonRenderState;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.spider.Spider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Token mobs use their base mob's model, with their own texture from TokenTextures (vanilla's recoloured by
 * token_looks.txt). Until that texture exists, or if it can't be made, the vanilla texture is tinted instead.
 */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class TokenMobRenderers {
    private TokenMobRenderers() {}

    /** A drowned token's state carries its id, so its outer layer can be swapped too (mixin.client.DrownedOuterLayerMixin). */
    public static final class TokenDrownedState extends ZombieRenderState {
        public String token = "";
    }

    /** A stray or bogged token's state carries its id, so its rags or moss can be swapped too (mixin.client.SkeletonClothingLayerMixin). */
    public interface Clothed {
        String token();
    }

    public static final class TokenStrayState extends SkeletonRenderState implements Clothed {
        public String token = "";

        @Override
        public String token() {
            return token;
        }
    }

    public static final class TokenBoggedState extends BoggedRenderState implements Clothed {
        public String token = "";

        @Override
        public String token() {
            return token;
        }
    }

    private static int tint(String id, int argb) {
        return TokenTextures.body(id) != null ? 0xFFFFFFFF : argb;
    }

    private static Identifier tex(String id, Identifier vanilla) {
        Identifier own = TokenTextures.body(id);
        return own != null ? own : vanilla;
    }

    /** Zombie kinds: a baby uses the recoloured baby texture (its model has its own layout). */
    private static Identifier tex(String id, boolean baby, Identifier vanilla) {
        if (!baby) return tex(id, vanilla);
        Identifier own = TokenTextures.baby(id);
        return own != null ? own : vanilla;
    }

    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.tokens()) {
            EntityType type = TokenMobRegistry.TYPES.get(t.id()).get();
            int argb = 0xFF000000 | t.tint();
            String id = t.id();
            switch (t.base()) {
                case "zombie" -> event.registerEntityRenderer(type, ctx -> new ZombieRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(ZombieRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(ZombieRenderState s) { return tex(id, s.isBaby, super.getTextureLocation(s)); }
                });
                case "husk" -> event.registerEntityRenderer(type, ctx -> new HuskRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(ZombieRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(ZombieRenderState s) { return tex(id, s.isBaby, super.getTextureLocation(s)); }
                });
                case "drowned" -> event.registerEntityRenderer(type, ctx -> new DrownedRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(ZombieRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(ZombieRenderState s) { return tex(id, s.isBaby, super.getTextureLocation(s)); }
                    @Override public ZombieRenderState createRenderState() {
                        TokenDrownedState s = new TokenDrownedState();
                        s.token = id;
                        return s;
                    }
                });
                case "skeleton" -> event.registerEntityRenderer(type, ctx -> new SkeletonRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(SkeletonRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(SkeletonRenderState s) { return tex(id, super.getTextureLocation(s)); }
                });
                case "stray" -> event.registerEntityRenderer(type, ctx -> new StrayRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(SkeletonRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(SkeletonRenderState s) { return tex(id, super.getTextureLocation(s)); }
                    @Override public SkeletonRenderState createRenderState() {
                        TokenStrayState s = new TokenStrayState();
                        s.token = id;
                        return s;
                    }
                });
                case "bogged" -> event.registerEntityRenderer(type, ctx -> new BoggedRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(BoggedRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(BoggedRenderState s) { return tex(id, super.getTextureLocation(s)); }
                    @Override public BoggedRenderState createRenderState() {
                        TokenBoggedState s = new TokenBoggedState();
                        s.token = id;
                        return s;
                    }
                });
                case "spider" -> event.registerEntityRenderer(type, ctx -> new SpiderRenderer<Spider>(ctx) {
                    @Override protected int getModelTint(LivingEntityRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(LivingEntityRenderState s) { return tex(id, super.getTextureLocation(s)); }
                });
                case "creeper" -> event.registerEntityRenderer(type, ctx -> new CreeperRenderer(ctx) {
                    { addLayer(new TokenEyesLayer<>(this, id)); }
                    @Override protected int getModelTint(CreeperRenderState s) { return tint(id, argb); }
                    @Override public Identifier getTextureLocation(CreeperRenderState s) { return tex(id, super.getTextureLocation(s)); }
                });
                default -> Dominion.LOGGER.warn("No renderer for token base {}", t.base());
            }
        }
    }
}
