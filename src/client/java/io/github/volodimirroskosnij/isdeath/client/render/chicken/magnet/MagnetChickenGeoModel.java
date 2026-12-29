package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for world {@code magnet} Chickens (selecting distinct Red vs Blue
 * 3D geometry &amp; textures and applying safe absolute head tracking).
 */
public final class MagnetChickenGeoModel extends GeoModel<MagnetChickenGeoAnimatable> {

    @Override
    public ResourceLocation getModelResource(MagnetChickenGeoAnimatable animatable) {
        return MagnetChickenRendererSupport.getWorldModel(animatable.getRenderPole());
    }

    @Override
    public ResourceLocation getTextureResource(MagnetChickenGeoAnimatable animatable) {
        return MagnetChickenRendererSupport.getTexture(animatable.getRenderPole());
    }

    @Override
    public ResourceLocation getAnimationResource(MagnetChickenGeoAnimatable animatable) {
        return MagnetChickenRendererSupport.ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            MagnetChickenGeoAnimatable animatable,
            long instanceId,
            AnimationState<MagnetChickenGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head != null && modelData != null) {
            float yaw = MagnetChickenRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            float pitch = MagnetChickenRendererSupport.clampHeadPitch(modelData.headPitch());
            head.setRotY(yaw * Mth.DEG_TO_RAD);
            head.setRotX(pitch * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }
    }
}
