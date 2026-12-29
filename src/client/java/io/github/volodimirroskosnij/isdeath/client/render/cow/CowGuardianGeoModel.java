package io.github.volodimirroskosnij.isdeath.client.render.cow;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * Unified GeckoLib 4 model for all 10 poor village Guardian Cow variants:
 * caches resolved bone references and applies precomputed boolean visibility masks with zero
 * per-frame HashMap/HashSet lookups while preserving animated charge and headbutt head pitch.
 */
public final class CowGuardianGeoModel extends GeoModel<CowGuardianGeoAnimatable> {

    @Nullable
    private CoreGeoBone cachedHead;
    @Nullable
    private CoreGeoBone[] cachedOptionalBones;
    private int lastAppliedVariant = -1;

    @Override
    public ResourceLocation getModelResource(CowGuardianGeoAnimatable animatable) {
        return SektantCowRendererSupport.GUARDIAN_MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(CowGuardianGeoAnimatable animatable) {
        return SektantCowRendererSupport.getGuardianTexture(0);
    }

    @Override
    public ResourceLocation getAnimationResource(CowGuardianGeoAnimatable animatable) {
        return SektantCowRendererSupport.GUARDIAN_ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            CowGuardianGeoAnimatable animatable,
            long instanceId,
            AnimationState<CowGuardianGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head != this.cachedHead || this.cachedOptionalBones == null) {
            rebuildBoneCache(head);
        }

        Entity entity = animationState.getData(DataTickets.ENTITY);
        byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
        boolean preserveAnimPitch = animatable.isHeadbuttPlaying(instanceId)
                || ((flags & SektantCowMath.ACTION_FLAG_ACTIVE_MOVE) != 0 && animationState.isMoving());

        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head != null && modelData != null) {
            float yaw = SektantCowRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            float pitch = SektantCowRendererSupport.clampHeadPitch(modelData.headPitch());
            float actionPitchRad = preserveAnimPitch
                    ? Mth.clamp(head.getRotX(), -0.85f, 0.85f)
                    : 0.0f;
            head.setRotY(yaw * Mth.DEG_TO_RAD);
            head.setRotX(Mth.clamp(actionPitchRad + pitch * Mth.DEG_TO_RAD, -1.05f, 1.05f));
            head.setRotZ(0.0f);
        }

        int variant = SektantCowModule.getVisualGuardianVariant(entity);
        if (variant != this.lastAppliedVariant && this.cachedOptionalBones != null) {
            boolean[] mask = SektantCowRendererSupport.getVisibilityMask(variant);
            CoreGeoBone[] bones = this.cachedOptionalBones;
            for (int i = 0; i < bones.length; i++) {
                CoreGeoBone bone = bones[i];
                if (bone != null) {
                    bone.setHidden(!mask[i]);
                }
            }
            this.lastAppliedVariant = variant;
        }
    }

    private void rebuildBoneCache(@Nullable CoreGeoBone head) {
        this.cachedHead = head;
        List<String> names = SektantCowRendererSupport.ALL_GUARDIAN_OPTIONAL_BONES;
        CoreGeoBone[] resolved = new CoreGeoBone[names.size()];
        for (int i = 0; i < names.size(); i++) {
            resolved[i] = getAnimationProcessor().getBone(names.get(i));
        }
        this.cachedOptionalBones = resolved;
        this.lastAppliedVariant = -1;
    }
}
