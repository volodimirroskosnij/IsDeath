package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.animal.Chicken;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Renders the animated golden enchantment shimmer overlay across a lightning-charged
 * {@code magnet} Chicken's 3D world model.
 */
public final class MagnetGoldenGlintLayer extends GeoRenderLayer<MagnetChickenGeoAnimatable> {

    private final MagnetChickenGeoRenderer parentRenderer;

    public MagnetGoldenGlintLayer(MagnetChickenGeoRenderer renderer) {
        super(renderer);
        this.parentRenderer = renderer;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MagnetChickenGeoAnimatable animatable,
            BakedGeoModel bakedModel,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        Chicken chicken = this.parentRenderer.getCurrentEntity();
        if (chicken == null || !MagnetChickenModule.isCharged(chicken)) {
            return;
        }
        float age = chicken.tickCount + partialTick;
        RenderType glintType = MagnetChickenRendererSupport.createGoldenGlintRenderType(age);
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
