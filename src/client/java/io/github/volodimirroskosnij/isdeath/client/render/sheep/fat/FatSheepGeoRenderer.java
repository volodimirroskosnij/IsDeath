package io.github.volodimirroskosnij.isdeath.client.render.sheep.fat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.Sheep;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for one growth stage of Fat Sheep ("Жирич"), applying continuous growth scaling,
 * dynamic ground shadow sizing, and per-bone 16-color + {@code jeb_} rainbow wool tinting.
 */
public final class FatSheepGeoRenderer extends GeoReplacedEntityRenderer<Sheep, FatSheepGeoAnimatable> {

    public FatSheepGeoRenderer(EntityRendererProvider.Context renderManager, int stage) {
        super(renderManager, new FatSheepGeoModel(stage), new FatSheepGeoAnimatable());
        this.shadowRadius = 0.5f;
    }

    @Override
    public void render(
            Sheep entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        int eatCount = FatSheepController.getSyncedEatCount(entity);
        this.shadowRadius = FatSheepGrowthMath.computeShadowRadius(eatCount);
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public void preRender(
            PoseStack poseStack,
            FatSheepGeoAnimatable animatable,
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
        super.preRender(
                poseStack, animatable, model, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha
        );
        Sheep entity = this.currentEntity;
        if (entity != null) {
            float scale = FatSheepGrowthMath.computeRenderScale(FatSheepController.getSyncedEatCount(entity));
            if (Math.abs(scale - 1.0f) > 1.0E-4f) {
                poseStack.scale(scale, scale, scale);
            }
        }
    }

    @Override
    public void renderRecursively(
            PoseStack poseStack,
            FatSheepGeoAnimatable animatable,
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
        Sheep entity = this.currentEntity;
        if (entity != null && FatSheepRendererSupport.isWoolTintBone(bone.getName())) {
            float[] rgb = FatSheepRendererSupport.computeWoolRgb(
                    entity.getColor(),
                    FatSheepRendererSupport.isJebRainbow(entity),
                    entity.getId(),
                    entity.tickCount,
                    partialTick
            );
            r *= rgb[0];
            g *= rgb[1];
            b *= rgb[2];
        }
        super.renderRecursively(
                poseStack, animatable, bone, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, r, g, b, alpha
        );
    }
}
