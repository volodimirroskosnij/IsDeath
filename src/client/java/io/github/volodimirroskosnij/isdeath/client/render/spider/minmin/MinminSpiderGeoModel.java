package io.github.volodimirroskosnij.isdeath.client.render.spider.minmin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for the {@code minmin} venomous micro-spider with safe absolute head tracking.
 */
public final class MinminSpiderGeoModel extends GeoModel<MinminSpiderGeoAnimatable> {

    @Override
    public ResourceLocation getModelResource(MinminSpiderGeoAnimatable animatable) {
        return MinminSpiderRendererSupport.MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(MinminSpiderGeoAnimatable animatable) {
        return MinminSpiderRendererSupport.TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(MinminSpiderGeoAnimatable animatable) {
        return MinminSpiderRendererSupport.ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            MinminSpiderGeoAnimatable animatable,
            long instanceId,
            AnimationState<MinminSpiderGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head != null && modelData != null) {
            Entity entity = animationState.getData(DataTickets.ENTITY);
            byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
            float bitePitchRad = MinminSpiderRendererSupport.isBitingFlags(flags)
                    ? Mth.clamp(head.getRotX(), -0.60f, 0.60f)
                    : 0.0f;
            float yaw = MinminSpiderRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            float pitch = MinminSpiderRendererSupport.clampHeadPitch(modelData.headPitch());
            head.setRotY(yaw * Mth.DEG_TO_RAD);
            head.setRotX(bitePitchRad + pitch * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }
    }
}
