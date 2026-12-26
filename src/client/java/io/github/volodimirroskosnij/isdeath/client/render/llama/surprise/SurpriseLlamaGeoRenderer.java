package io.github.volodimirroskosnij.isdeath.client.render.llama.surprise;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.horse.Llama;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for Surprise Llama ("Нежданчик") with per-bottle random vibrant potion tinting
 * across all 7 flasks (both diffuse and full-bright emissive {@link SurpriseLlamaGlowLayer}).
 */
public final class SurpriseLlamaGeoRenderer extends GeoReplacedEntityRenderer<Llama, SurpriseLlamaGeoAnimatable> {

    public SurpriseLlamaGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new SurpriseLlamaGeoModel(), new SurpriseLlamaGeoAnimatable());
        this.shadowRadius = 0.7f;
        addRenderLayer(new SurpriseLlamaGlowLayer(this));
    }

    @Override
    public void renderRecursively(
            PoseStack poseStack,
            SurpriseLlamaGeoAnimatable animatable,
            GeoBone bone,
            RenderType renderType,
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
        float r = red;
        float g = green;
        float b = blue;
        Llama entity = this.currentEntity;
        if (entity != null) {
            int slot = SurpriseLlamaRendererSupport.getLiquidBoneSlot(bone.getName());
            if (slot >= 0) {
                int rgb = SurpriseLlamaRendererSupport.getPotionColorRgb(entity.getUUID(), slot);
                r *= ((rgb >> 16) & 0xFF) / 255.0f;
                g *= ((rgb >> 8) & 0xFF) / 255.0f;
                b *= (rgb & 0xFF) / 255.0f;
            }
        }
        super.renderRecursively(
                poseStack, animatable, bone, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, r, g, b, alpha
        );
    }
}
