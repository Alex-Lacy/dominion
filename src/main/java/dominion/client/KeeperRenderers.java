package dominion.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dominion.Dominion;
import dominion.mobs.keepers.KeeperOfTheSea;
import dominion.mobs.keepers.KeeperRegistry;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.WitherBossRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.WitherRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jspecify.annotations.Nullable;

/**
 * The keepers' looks. The Keeper of the Void is the wither's model with the wither's texture recoloured into
 * void blacks and violets when resources load (nothing of vanilla's art ships; a plain dark tint if that
 * fails). The Keeper of the Sea has its own model and texture.
 */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class KeeperRenderers {
    private KeeperRenderers() {}

    private static final Identifier SEA_TEXTURE = Identifier.fromNamespaceAndPath(Dominion.MODID, "textures/entity/keeper_of_the_sea.png");
    private static final Identifier SEA_EYES = Identifier.fromNamespaceAndPath(Dominion.MODID, "textures/entity/keeper_of_the_sea_eyes.png");
    private static final Identifier VOID_TEXTURE = Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper/keeper_of_the_void");
    /** The void keeper's glow: its eyes, mouths and rib tips alone, and a plain swatch for its crown and heart. */
    private static final Identifier VOID_GLOW = Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper/keeper_of_the_void_glow");
    private static final Identifier VOID_CROWN = Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper/keeper_of_the_void_crown");
    static final int VOID_LIGHT = 0xFFD6AAFF;
    private static volatile boolean voidMade;

    /** Blocks the sea keeper is drawn per model unit: 74 units nose to fluke makes it about 20 blocks long. */
    static final float SEA_SCALE = 4.6f;
    static final int DOUBLED_TINT = 0xFFD2B4FF;
    /** The brood: the same whale, about 2 blocks long. */
    static final float BROOD_SCALE = 0.8f; // the model at this size fills its 0.9-block hitbox

    /** The sea keeper's particles move as their nearest vanilla kin do, with art of their own (KeeperParticles). */
    @SubscribeEvent
    static void particles(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(dominion.mobs.keepers.KeeperParticles.SEA_FOAM.get(), net.minecraft.client.particle.BubblePopParticle.Provider::new);
        event.registerSpriteSet(dominion.mobs.keepers.KeeperParticles.SEA_SPRAY.get(), net.minecraft.client.particle.SplashParticle.Provider::new);
        event.registerSpriteSet(dominion.mobs.keepers.KeeperParticles.SPOUT_MIST.get(), net.minecraft.client.particle.PlayerCloudParticle.Provider::new);
        event.registerSpriteSet(dominion.mobs.keepers.KeeperParticles.SONG_RIPPLE.get(), net.minecraft.client.particle.EndRodParticle.Provider::new);
    }

    @SubscribeEvent
    static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(KeeperOfTheSeaModel.LAYER, KeeperOfTheSeaModel::createBodyLayer);
        event.registerLayerDefinition(KeeperCrownModel.LAYER, KeeperCrownModel::createLayer);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(KeeperRegistry.KEEPER_OF_THE_VOID.get(), VoidRenderer::new);
        event.registerEntityRenderer(KeeperRegistry.KEEPER_OF_THE_SEA.get(), SeaRenderer::new);
        event.registerEntityRenderer(KeeperRegistry.KEEPER_BROOD.get(), ctx -> new SeaRenderer<dominion.mobs.keepers.KeeperBrood>(ctx, BROOD_SCALE, 0.4f, true));
    }

    @SubscribeEvent
    static void onReloadListeners(AddClientReloadListenersEvent event) {
        event.addListener(Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper_textures"), (ResourceManagerReloadListener) KeeperRenderers::makeVoidTexture);
    }

    static final class VoidRenderer extends WitherBossRenderer {
        VoidRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            KeeperCrownModel crown = new KeeperCrownModel(ctx.bakeLayer(KeeperCrownModel.LAYER));
            // Against the End's black sky the body all but vanishes: its eyes, mouths and rib tips glow instead.
            addLayer(new net.minecraft.client.renderer.entity.layers.EyesLayer<WitherRenderState, net.minecraft.client.model.monster.wither.WitherBossModel>(this) {
                @Override
                public void submit(PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector collector, int light, WitherRenderState state, float yRot, float xRot) {
                    if (voidMade) super.submit(pose, collector, light, state, yRot, xRot);
                }

                @Override
                public net.minecraft.client.renderer.rendertype.RenderType renderType() {
                    return net.minecraft.client.renderer.rendertype.RenderTypes.eyes(VOID_GLOW);
                }
            });
            // Its own feature: the crown and the heart (KeeperCrownModel), glowing too.
            addLayer(new net.minecraft.client.renderer.entity.layers.RenderLayer<WitherRenderState, net.minecraft.client.model.monster.wither.WitherBossModel>(this) {
                @Override
                public void submit(PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector collector, int light, WitherRenderState state, float yRot, float xRot) {
                    if (!voidMade) return;
                    collector.order(1).submitModel(crown, state, pose, net.minecraft.client.renderer.rendertype.RenderTypes.eyes(VOID_CROWN), light,
                            net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, state.outlineColor);
                }
            });
        }

        @Override
        public Identifier getTextureLocation(WitherRenderState state) {
            return voidMade ? VOID_TEXTURE : super.getTextureLocation(state);
        }

        @Override
        protected int getModelTint(WitherRenderState state) {
            return voidMade ? 0xFFFFFFFF : 0xFF2A2040;
        }
    }

    /** The sea keeper's render state: its action (KeeperOfTheSea.CIRCLE and the rest), the one before, and ticks into it. */
    static final class SeaState extends LivingEntityRenderState {
        int action, lastAction;
        float actionTime = 1000;
    }

    static final class SeaRenderer<T extends net.minecraft.world.entity.Mob> extends MobRenderer<T, LivingEntityRenderState, KeeperOfTheSeaModel> {
        /** Most blocks above its eye to look for light when the eye is inside a block. */
        private static final int LIGHT_REACH = 8;
        private final float size;
        private final boolean brood;

        SeaRenderer(EntityRendererProvider.Context ctx) {
            this(ctx, SEA_SCALE, 2.5f, false);
        }

        SeaRenderer(EntityRendererProvider.Context ctx, float size, float shadow, boolean brood) {
            super(ctx, new KeeperOfTheSeaModel(ctx.bakeLayer(KeeperOfTheSeaModel.LAYER)), shadow);
            this.size = size;
            this.brood = brood;
            // Its eyes glow, so it can be read in dark water and against a night sky.
            addLayer(new net.minecraft.client.renderer.entity.layers.EyesLayer<LivingEntityRenderState, KeeperOfTheSeaModel>(this) {
                @Override
                public net.minecraft.client.renderer.rendertype.RenderType renderType() {
                    return net.minecraft.client.renderer.rendertype.RenderTypes.eyes(SEA_EYES);
                }
            });
        }

        /** A doubled keeper (scaled up 30%) and its brood are tinted a little purple, so a doubled keeper reads at a glance. */
        @Override
        protected int getModelTint(LivingEntityRenderState state) {
            return brood || state.scale > 1.05f ? DOUBLED_TINT : 0xFFFFFFFF;
        }

        @Override
        public LivingEntityRenderState createRenderState() {
            return new SeaState();
        }

        /** Carries what the keeper is doing to the model, so each attack has its own pose. */
        @Override
        public void extractRenderState(T entity, LivingEntityRenderState state, float partial) {
            super.extractRenderState(entity, state, partial);
            if (state instanceof SeaState sea && entity instanceof KeeperOfTheSea keeper) {
                sea.action = Math.max(0, keeper.shownAction);
                sea.lastAction = keeper.lastAction;
                sea.actionTime = keeper.tickCount - keeper.shownSince + partial;
                float pitch = keeper.drawnPitch(partial);
                sea.xRot = sea.isUpsideDown ? -pitch : pitch;
            }
        }

        @Override
        protected int getSkyLightLevel(T entity, BlockPos eye) {
            return lightAbove(entity, LightLayer.SKY, eye, super.getSkyLightLevel(entity, eye));
        }

        @Override
        protected int getBlockLightLevel(T entity, BlockPos eye) {
            return lightAbove(entity, LightLayer.BLOCK, eye, super.getBlockLightLevel(entity, eye));
        }

        /**
         * The keeper is lit from its eye, where a solid block leaves no light. There it takes the brightest from its
         * eye up to its back, and on up through solid blocks to the first open one. No further, so shut under a roof
         * it stays dark.
         */
        private int lightAbove(T entity, LightLayer layer, BlockPos eye, int light) {
            if (brood || !solid(entity, eye)) return light;
            int back = Mth.floor(entity.getY() + entity.getBbHeight());
            for (int i = 1; i <= LIGHT_REACH; i++) {
                BlockPos pos = eye.above(i);
                light = Math.max(light, entity.level().getBrightness(layer, pos));
                if (pos.getY() >= back && !solid(entity, pos)) break;
            }
            return light;
        }

        private static boolean solid(net.minecraft.world.entity.Mob entity, BlockPos pos) {
            return entity.level().getBlockState(pos).isSuffocating(entity.level(), pos);
        }

        @Override
        public Identifier getTextureLocation(LivingEntityRenderState state) {
            return SEA_TEXTURE;
        }

        @Override
        protected void scale(LivingEntityRenderState state, PoseStack pose) {
            pose.scale(size, size, size);
        }

        /** Turns with its heading, and pitches nose up or down about the middle of its body. */
        @Override
        protected void setupRotations(LivingEntityRenderState state, PoseStack pose, float bodyRot, float entityScale) {
            super.setupRotations(state, pose, bodyRot, entityScale);
            float mid = 7.0f / 16.0f * size;
            pose.translate(0.0f, mid, 0.0f);
            pose.rotateDegrees(Axis.XP, -state.xRot);
            pose.translate(0.0f, -mid, 0.0f);
        }

        /** The model is far bigger than its hitbox: don't cull it while any of it could be on screen. */
        @Override
        protected AABB getBoundingBoxForCulling(T entity, float partialTick) {
            return entity.getBoundingBox().inflate(3.2 * size * entity.getScale());
        }
    }

    /** Recolours the wither's texture: dark pixels to void black, mid tones to deep violet, the brightest (eyes, ribs) pale. */
    static void makeVoidTexture(ResourceManager resources) {
        try (InputStream in = resources.open(Identifier.withDefaultNamespace("textures/entity/wither/wither.png")); NativeImage src = NativeImage.read(in)) {
            int w = src.getWidth(), h = src.getHeight();
            NativeImage out = new NativeImage(w, h, false), glow = new NativeImage(w, h, true);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = src.getPixel(x, y);
                    out.setPixel(x, y, voidColour(argb));
                    if (glows(argb)) glow.setPixel(x, y, VOID_LIGHT);
                }
            }
            NativeImage swatch = new NativeImage(16, 16, false);
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) swatch.setPixel(x, y, VOID_LIGHT);
            DynamicTexture tex = new DynamicTexture(() -> "Dominion keeper of the void", out);
            tex.upload();
            Minecraft.getInstance().getTextureManager().register(VOID_TEXTURE, tex);
            DynamicTexture glowTex = new DynamicTexture(() -> "Dominion keeper of the void glow", glow);
            glowTex.upload();
            Minecraft.getInstance().getTextureManager().register(VOID_GLOW, glowTex);
            DynamicTexture crownTex = new DynamicTexture(() -> "Dominion keeper of the void crown", swatch);
            crownTex.upload();
            Minecraft.getInstance().getTextureManager().register(VOID_CROWN, crownTex);
            voidMade = true;
        } catch (Exception e) {
            voidMade = false;
            Dominion.LOGGER.warn("Could not make the Keeper of the Void's texture, tinting the wither's: {}", e.toString());
        }
    }

    /** The wither's light pixels (eyes, mouths, rib tips) are the ones that glow on the keeper. */
    static boolean glows(int argb) {
        if ((argb >>> 24) == 0) return false;
        return Math.max((argb >> 16) & 0xff, Math.max((argb >> 8) & 0xff, argb & 0xff)) > 150;
    }

    /** ARGB in, ARGB out. */
    static int voidColour(int argb) {
        int a = argb >>> 24;
        if (a == 0) return argb;
        int r = (argb >> 16) & 0xff, g = (argb >> 8) & 0xff, b = argb & 0xff;
        float v = Math.max(r, Math.max(g, b)) / 255.0f;
        int[] c;
        if (v > 0.75f) {
            c = lerp(0x9C8AD0, 0xE6DEFF, (v - 0.75f) / 0.25f);
        } else if (v > 0.3f) {
            c = lerp(0x1E1236, 0x4A2E7A, (v - 0.3f) / 0.45f);
        } else {
            c = lerp(0x040307, 0x1E1236, v / 0.3f);
        }
        return (a << 24) | (c[0] << 16) | (c[1] << 8) | c[2];
    }

    private static int[] lerp(int from, int to, float t) {
        t = Math.max(0, Math.min(1, t));
        int[] c = new int[3];
        for (int i = 0; i < 3; i++) {
            int shift = 16 - 8 * i;
            int f = (from >> shift) & 0xff, e = (to >> shift) & 0xff;
            c[i] = Math.round(f + (e - f) * t);
        }
        return c;
    }

    static @Nullable Identifier voidTexture() {
        return voidMade ? VOID_TEXTURE : null;
    }
}
