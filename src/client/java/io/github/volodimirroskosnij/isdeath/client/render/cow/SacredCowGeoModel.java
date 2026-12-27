package io.github.volodimirroskosnij.isdeath.client.render.cow;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model for the Sacred Cow with safe absolute head look-at tracking.
 */
public final class SacredCowGeoModel extends GeoModel<SacredCowGeoAnimatable> {

    @Override
    public ResourceLocation getModelResource(SacredCowGeoAnimatable animatable) {
        return SektantCowRendererSupport.SACRED_MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(SacredCowGeoAnimatable animatable) {
        return SektantCowRendererSupport.SACRED_TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(SacredCowGeoAnimatable animatable) {
        return SektantCowRendererSupport.SACRED_ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            SacredCowGeoAnimatable animatable,
            long instanceId,
            AnimationState<SacredCowGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head != null && modelData != null) {
            float yaw = SektantCowRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            float pitch = SektantCowRendererSupport.clampHeadPitch(modelData.headPitch());
            head.setRotY(yaw * Mth.DEG_TO_RAD);
            head.setRotX(pitch * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }
    }
}
