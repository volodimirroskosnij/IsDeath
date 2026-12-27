package io.github.volodimirroskosnij.isdeath.client.render.cow;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.animal.Cow;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Full-bright emissive GeckoLib render layer for the Sacred Cow's glowing emerald Totem eyes,
 * floating golden halo, orbiting Totem crystals, medallion, and wing tips.
 */
public final class SacredCowGlowLayer extends GeoRenderLayer<SacredCowGeoAnimatable> {

    private static final RenderType GLOW_RENDER_TYPE =
            RenderType.eyes(SektantCowRendererSupport.SACRED_GLOW_TEXTURE);

    private final SacredCowGeoRenderer cowRenderer;

    public SacredCowGlowLayer(SacredCowGeoRenderer renderer) {
        super(renderer);
        this.cowRenderer = renderer;
    }

    @Override
    public void render(
            PoseStack poseStack,
            SacredCowGeoAnimatable animatable,
            BakedGeoModel bakedModel,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        Cow cow = this.cowRenderer.getCurrentEntity();
        if (cow == null || cow.isInvisible()) {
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
