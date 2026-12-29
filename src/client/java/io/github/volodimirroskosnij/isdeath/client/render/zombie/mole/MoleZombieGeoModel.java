package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for Mole Zombie preserving the 96x96 Undead Miner UV layout
 * and adding smooth look-at head tracking on top of keyframed animations.
 */
public final class MoleZombieGeoModel extends GeoModel<MoleZombieGeoAnimatable> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/mole_zombie.geo.json");
    private static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/mole_zombie.animation.json");

    @Override
    public ResourceLocation getModelResource(MoleZombieGeoAnimatable animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(MoleZombieGeoAnimatable animatable) {
        return MoleRendererSupport.DEFAULT_TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(MoleZombieGeoAnimatable animatable) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            MoleZombieGeoAnimatable animatable,
            long instanceId,
            AnimationState<MoleZombieGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head == null) {
            return;
        }
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (modelData != null) {
            float clampedYaw = MoleRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            float clampedPitch = MoleRendererSupport.clampHeadPitch(modelData.headPitch());
            // Absolute assignment prevents GeckoLib's markRotationAsChanged() from accumulating across frames
            head.setRotY(clampedYaw * Mth.DEG_TO_RAD);
            head.setRotX(clampedPitch * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }
    }
}
