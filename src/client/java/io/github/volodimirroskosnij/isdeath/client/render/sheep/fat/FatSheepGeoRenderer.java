package io.github.volodimirroskosnij.isdeath.client.render.sheep.fat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for one growth stage of Fat Sheep ("Жирич"), applying continuous growth scaling,
 * dynamic ground shadow sizing, and zero-allocation per-bone 16-color + {@code jeb_} rainbow wool tinting.
 */
public final class FatSheepGeoRenderer extends GeoReplacedEntityRenderer<Sheep, FatSheepGeoAnimatable> {

    private float cachedWoolR = 1.0f;
    private float cachedWoolG = 1.0f;
    private float cachedWoolB = 1.0f;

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
            updateCachedWoolRgb(entity, partialTick);
        } else {
            this.cachedWoolR = 1.0f;
            this.cachedWoolG = 1.0f;
            this.cachedWoolB = 1.0f;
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
        if (this.currentEntity != null && FatSheepRendererSupport.isWoolTintBone(bone.getName())) {
            r *= this.cachedWoolR;
            g *= this.cachedWoolG;
            b *= this.cachedWoolB;
        }
        super.renderRecursively(
                poseStack, animatable, bone, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, r, g, b, alpha
        );
    }

    private void updateCachedWoolRgb(Sheep entity, float partialTick) {
        if (FatSheepRendererSupport.isJebRainbow(entity)) {
            int n = Math.floorDiv(entity.tickCount, 25) + entity.getId();
            int count = DyeColor.values().length;
            float frac = ((entity.tickCount % 25) + partialTick) / 25.0f;
            float[] a = Sheep.getColorArray(DyeColor.byId(Math.floorMod(n, count)));
            float[] b = Sheep.getColorArray(DyeColor.byId(Math.floorMod(n + 1, count)));
            this.cachedWoolR = a[0] * (1.0f - frac) + b[0] * frac;
            this.cachedWoolG = a[1] * (1.0f - frac) + b[1] * frac;
            this.cachedWoolB = a[2] * (1.0f - frac) + b[2] * frac;
            return;
        }
        DyeColor color = entity.getColor();
        float[] rgb = Sheep.getColorArray(color != null ? color : DyeColor.WHITE);
        this.cachedWoolR = rgb[0];
        this.cachedWoolG = rgb[1];
        this.cachedWoolB = rgb[2];
    }
}
