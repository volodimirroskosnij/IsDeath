package io.github.volodimirroskosnij.isdeath.client.render.llama.surprise;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.animal.horse.Llama;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Emissive GeckoLib render layer using vanilla {@link RenderType#eyes} (works reliably across all OpenGL
 * drivers without erasing diffuse pixels like {@code AutoGlowingGeoLayer}) so every random-colored potion
 * flask, goggle lens, and hat star glows vibrantly.
 */
public final class SurpriseLlamaGlowLayer extends GeoRenderLayer<SurpriseLlamaGeoAnimatable> {

    private static final RenderType GLOW_RENDER_TYPE =
            RenderType.eyes(SurpriseLlamaRendererSupport.GLOW_TEXTURE);

    private final SurpriseLlamaGeoRenderer llamaRenderer;

    public SurpriseLlamaGlowLayer(SurpriseLlamaGeoRenderer renderer) {
        super(renderer);
        this.llamaRenderer = renderer;
    }

    @Override
    public void render(
            PoseStack poseStack,
            SurpriseLlamaGeoAnimatable animatable,
            BakedGeoModel bakedModel,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        Llama llama = this.llamaRenderer.getCurrentEntity();
        if (llama == null || llama.isInvisible()) {
            return;
        }
        getRenderer().reRender(
                bakedModel,
                poseStack,
                bufferSource,
                animatable,
                GLOW_RENDER_TYPE,
                bufferSource.getBuffer(GLOW_RENDER_TYPE),
                partialTick,
                LightTexture.FULL_SKY,
                OverlayTexture.NO_OVERLAY,
                1.0f,
                1.0f,
                1.0f,
                1.0f
        );
    }
}
