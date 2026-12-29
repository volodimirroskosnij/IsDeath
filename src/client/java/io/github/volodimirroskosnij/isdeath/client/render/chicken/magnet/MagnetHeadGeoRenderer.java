package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * GeckoLib 4 object renderer for the dedicated head-perched {@code magnet} Chicken model at
 * {@code 0.5x} scale, centered cleanly at {@code (0, 0, 0)} with an animated golden enchantment
 * glint layer when charged by lightning.
 */
public final class MagnetHeadGeoRenderer extends GeoObjectRenderer<MagnetHeadGeoAnimatable> {

    public MagnetHeadGeoRenderer() {
        super(new MagnetHeadGeoModel());
        withScale(MagnetChickenMath.SCALE);
        addRenderLayer(new HeadGoldenGlintLayer(this));
    }

    @Override
    public void preRender(
            PoseStack poseStack,
            MagnetHeadGeoAnimatable animatable,
            BakedGeoModel model,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            boolean isReRender,
            float partialTick,
            int packedLight,
            int packedOverlay,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
        scaleModelForRender(
                this.scaleWidth, this.scaleHeight, poseStack, animatable, model,
                isReRender, partialTick, packedLight, packedOverlay
        );
    }

    private static final class HeadGoldenGlintLayer extends GeoRenderLayer<MagnetHeadGeoAnimatable> {

        HeadGoldenGlintLayer(MagnetHeadGeoRenderer renderer) {
            super(renderer);
        }

        @Override
        public void render(
                PoseStack poseStack,
                MagnetHeadGeoAnimatable animatable,
                BakedGeoModel bakedModel,
                RenderType renderType,
                MultiBufferSource bufferSource,
                VertexConsumer buffer,
                float partialTick,
                int packedLight,
                int packedOverlay
        ) {
            if (!animatable.isCharged()) {
                return;
            }
            RenderType glintType = MagnetChickenRendererSupport.createGoldenGlintRenderType(
                    (float) animatable.getRenderTick());
            VertexConsumer glintBuffer = bufferSource.getBuffer(glintType);
            getRenderer().reRender(
                    bakedModel,
                    poseStack,
                    bufferSource,
                    animatable,
                    glintType,
                    glintBuffer,
                    partialTick,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    1.0f,
                    0.88f,
                    0.35f,
                    0.85f
            );
        }
    }
}
