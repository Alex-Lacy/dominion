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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.spider.Spider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Token mobs use their base mob's model and texture, recoloured with a tint (no new art files: the
 * renderer multiplies the vanilla texture by the token's colour).
 */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class TokenMobRenderers {
    private TokenMobRenderers() {}

    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.tokens()) {
            EntityType type = TokenMobRegistry.TYPES.get(t.id()).get();
            int argb = 0xFF000000 | t.tint();
            switch (t.base()) {
                case "zombie" -> event.registerEntityRenderer(type, ctx -> new ZombieRenderer(ctx) {
                    @Override protected int getModelTint(ZombieRenderState s) { return argb; }
                });
                case "husk" -> event.registerEntityRenderer(type, ctx -> new HuskRenderer(ctx) {
                    @Override protected int getModelTint(ZombieRenderState s) { return argb; }
                });
                case "drowned" -> event.registerEntityRenderer(type, ctx -> new DrownedRenderer(ctx) {
                    @Override protected int getModelTint(ZombieRenderState s) { return argb; }
                });
                case "skeleton" -> event.registerEntityRenderer(type, ctx -> new SkeletonRenderer(ctx) {
                    @Override protected int getModelTint(SkeletonRenderState s) { return argb; }
                });
                case "stray" -> event.registerEntityRenderer(type, ctx -> new StrayRenderer(ctx) {
                    @Override protected int getModelTint(SkeletonRenderState s) { return argb; }
                });
                case "bogged" -> event.registerEntityRenderer(type, ctx -> new BoggedRenderer(ctx) {
                    @Override protected int getModelTint(BoggedRenderState s) { return argb; }
                });
                case "spider" -> event.registerEntityRenderer(type, ctx -> new SpiderRenderer<Spider>(ctx) {
                    @Override protected int getModelTint(LivingEntityRenderState s) { return argb; }
                });
                case "creeper" -> event.registerEntityRenderer(type, ctx -> new CreeperRenderer(ctx) {
                    @Override protected int getModelTint(CreeperRenderState s) { return argb; }
                });
                default -> Dominion.LOGGER.warn("No renderer for token base {}", t.base());
            }
        }
    }
}
