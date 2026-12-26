package io.github.volodimirroskosnij.isdeath.client.render.llama.minigun;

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
 * Emissive GeckoLib render layer using vanilla {@link RenderType#eyes} for Minigun Llama's glowing red eyes,
 * targeting optic, and heated barrel bores without altering diffuse pixels.
 */
public final class MinigunLlamaGlowLayer extends GeoRenderLayer<MinigunLlamaGeoAnimatable> {

    private static final RenderType GLOW_RENDER_TYPE =
            RenderType.eyes(MinigunLlamaRendererSupport.GLOW_TEXTURE);

    private final MinigunLlamaGeoRenderer llamaRenderer;

    public MinigunLlamaGlowLayer(MinigunLlamaGeoRenderer renderer) {
        super(renderer);
        this.llamaRenderer = renderer;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MinigunLlamaGeoAnimatable animatable,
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
