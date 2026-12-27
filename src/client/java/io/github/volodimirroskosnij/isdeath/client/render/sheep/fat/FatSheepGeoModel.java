package io.github.volodimirroskosnij.isdeath.client.render.sheep.fat;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Sheep;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for one Fat Sheep stage ({@code stage1}, {@code stage2}, or {@code stage3})
 * with safe absolute head look-at tracking, smooth per-bone {@code wool_coat} growth morphing across stage
 * boundaries, and full sheared-wool visibility toggling (including Stage 1 leg cuffs).
 */
public final class FatSheepGeoModel extends GeoModel<FatSheepGeoAnimatable> {

    private static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/fat_sheep.animation.json");

    private final int stage;
    private final ResourceLocation modelResource;
    private final ResourceLocation textureResource;

    @Nullable
    private CoreGeoBone cachedHead;
    @Nullable
    private CoreGeoBone cachedWoolCoat;
    @Nullable
    private CoreGeoBone cachedHeadWool;
    @Nullable
    private CoreGeoBone[] cachedLegWoolBones;

    public FatSheepGeoModel(int stage) {
        int clamped = Mth.clamp(stage, 1, 3);
        this.stage = clamped;
        this.modelResource = new ResourceLocation(
                IsDeath.MOD_ID, "geo/entity/fat_sheep_stage" + clamped + ".geo.json");
        this.textureResource = new ResourceLocation(
                IsDeath.MOD_ID, "textures/entity/sheep/fat_sheep_stage" + clamped + ".png");
    }

    @Override
    public ResourceLocation getModelResource(FatSheepGeoAnimatable animatable) {
        return this.modelResource;
    }

    @Override
    public ResourceLocation getTextureResource(FatSheepGeoAnimatable animatable) {
        return this.textureResource;
    }

    @Override
    public ResourceLocation getAnimationResource(FatSheepGeoAnimatable animatable) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            FatSheepGeoAnimatable animatable,
            long instanceId,
            AnimationState<FatSheepGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head != this.cachedHead || this.cachedLegWoolBones == null) {
            rebuildBoneCache(head);
        }

        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head != null && modelData != null) {
            float yaw = FatSheepRendererSupport.clampHeadYawForStage(modelData.netHeadYaw(), this.stage);
            float pitch = FatSheepRendererSupport.clampHeadPitch(modelData.headPitch());
            float eatPitchRad = animatable.isEatAnimationPlaying(instanceId)
                    ? Mth.clamp(head.getRotX(), -0.85f, 0.85f)
                    : 0.0f;
            head.setRotY(yaw * Mth.DEG_TO_RAD);
            head.setRotX(eatPitchRad + pitch * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }

        Entity entity = animationState.getData(DataTickets.ENTITY);
        boolean hideWool = entity instanceof Sheep sheep && sheep.isSheared();
        int eatCount = entity instanceof Sheep sheep ? FatSheepController.getSyncedEatCount(sheep) : 0;

        CoreGeoBone woolCoat = this.cachedWoolCoat;
        if (woolCoat != null) {
            woolCoat.setHidden(hideWool);
            if (!hideWool) {
                // Smoothly bloat & sag wool_coat within Stage 1 and Stage 2 so 24->25 and 59->60 are seamless!
                // wool_coat has a scale keyframe in every move animation, and we assign posY absolutely (no drift).
                float morphSx = FatSheepGrowthMath.computeWoolCoatMorphScaleX(eatCount);
                float morphSy = FatSheepGrowthMath.computeWoolCoatMorphScaleY(eatCount);
                float morphSz = FatSheepGrowthMath.computeWoolCoatMorphScaleZ(eatCount);
                float sagY = FatSheepGrowthMath.computeWoolCoatSagOffsetY(eatCount);
                float animSx = Mth.clamp(woolCoat.getScaleX(), 0.90f, 1.10f);
                float animSy = Mth.clamp(woolCoat.getScaleY(), 0.90f, 1.10f);
                float animSz = Mth.clamp(woolCoat.getScaleZ(), 0.90f, 1.10f);
                woolCoat.setScaleX(animSx * morphSx);
                woolCoat.setScaleY(animSy * morphSy);
                woolCoat.setScaleZ(animSz * morphSz);
                woolCoat.setPosY(sagY);
            }
        }

        CoreGeoBone headWool = this.cachedHeadWool;
        if (headWool != null) {
            headWool.setHidden(hideWool);
        }

        CoreGeoBone[] legWoolBones = this.cachedLegWoolBones;
        if (legWoolBones != null) {
            for (int i = 0; i < legWoolBones.length; i++) {
                CoreGeoBone legWool = legWoolBones[i];
                if (legWool != null) {
                    legWool.setHidden(hideWool);
                }
            }
        }
    }

    private void rebuildBoneCache(@Nullable CoreGeoBone head) {
        this.cachedHead = head;
        this.cachedWoolCoat = getAnimationProcessor().getBone(FatSheepRendererSupport.BONE_WOOL_COAT);
        this.cachedHeadWool = getAnimationProcessor().getBone(FatSheepRendererSupport.BONE_HEAD_WOOL);
        int legCount = FatSheepRendererSupport.LEG_WOOL_BONES.length;
        CoreGeoBone[] resolved = new CoreGeoBone[legCount];
        for (int i = 0; i < legCount; i++) {
            resolved[i] = getAnimationProcessor().getBone(FatSheepRendererSupport.LEG_WOOL_BONES[i]);
        }
        this.cachedLegWoolBones = resolved;
    }
}
