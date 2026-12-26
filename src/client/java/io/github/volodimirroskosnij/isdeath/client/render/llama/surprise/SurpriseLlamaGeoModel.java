package io.github.volodimirroskosnij.isdeath.client.render.llama.surprise;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for Surprise Llama ({@code surprise_llama.geo.json}, texture, and animations),
 * applying head look-at tracking and syncing per-entity visibility of all 4 droppable side flasks
 * along with their tintable liquid child bones.
 */
public final class SurpriseLlamaGeoModel extends GeoModel<SurpriseLlamaGeoAnimatable> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/surprise_llama.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/llama/surprise_llama.png");
    private static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/surprise_llama.animation.json");

    @Override
    public ResourceLocation getModelResource(SurpriseLlamaGeoAnimatable animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(SurpriseLlamaGeoAnimatable animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(SurpriseLlamaGeoAnimatable animatable) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            SurpriseLlamaGeoAnimatable animatable,
            long instanceId,
            AnimationState<SurpriseLlamaGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head != null && modelData != null) {
            float yaw = SurpriseLlamaRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            float pitch = SurpriseLlamaRendererSupport.clampHeadPitch(modelData.headPitch());
            // Use absolute assignment so GeckoLib's markRotationAsChanged() can NEVER accumulate across frames!
            // During charge_spit, tickAnimation just wrote the fresh keyframe pitch into head.rotX.
            float spitPitchRad = animatable.isSpitAnimationPlaying(instanceId)
                    ? Mth.clamp(head.getRotX(), -0.35f, 0.35f)
                    : 0.0f;
            head.setRotY(yaw * Mth.DEG_TO_RAD);
            head.setRotX(spitPitchRad + pitch * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }

        // Sync visibility of all 4 droppable side flasks AND their liquid child bones every frame
        Entity entity = animationState.getData(DataTickets.ENTITY);
        int flasksRemaining = SurpriseLlamaModule.MAX_SIDE_FLASKS;
        if (entity instanceof IsDeathMobData data) {
            byte flags = data.isdeath$getActionFlags();
            flasksRemaining = Mth.clamp(
                    (flags & SurpriseLlamaModule.ACTION_FLASKS_MASK) >>> SurpriseLlamaModule.ACTION_FLASKS_SHIFT,
                    0,
                    SurpriseLlamaModule.MAX_SIDE_FLASKS
            );
        }
        for (int i = 0; i < SurpriseLlamaRendererSupport.FLASK_BONE_NAMES.length; i++) {
            boolean hidden = SurpriseLlamaRendererSupport.isFlaskBoneHidden(flasksRemaining, i);
            CoreGeoBone flaskBone = getAnimationProcessor().getBone(SurpriseLlamaRendererSupport.FLASK_BONE_NAMES[i]);
            if (flaskBone != null) {
                flaskBone.setHidden(hidden);
            }
            CoreGeoBone liquidBone = getAnimationProcessor().getBone(SurpriseLlamaRendererSupport.LIQUID_BONE_NAMES[i]);
            if (liquidBone != null) {
                liquidBone.setHidden(hidden);
            }
        }
    }
}
