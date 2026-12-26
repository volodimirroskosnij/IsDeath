package io.github.volodimirroskosnij.isdeath.client.render.llama.minigun;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for Minigun Llama ({@code minigun_llama.geo.json}, texture, and animations).
 */
public final class MinigunLlamaGeoModel extends GeoModel<MinigunLlamaGeoAnimatable> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/minigun_llama.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/llama/minigun_llama.png");
    private static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/minigun_llama.animation.json");

    @Override
    public ResourceLocation getModelResource(MinigunLlamaGeoAnimatable animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(MinigunLlamaGeoAnimatable animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(MinigunLlamaGeoAnimatable animatable) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            MinigunLlamaGeoAnimatable animatable,
            long instanceId,
            AnimationState<MinigunLlamaGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head == null) {
            return;
        }
        Entity entity = animationState.getData(DataTickets.ENTITY);
        byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
        if ((flags & MinigunLlamaModule.ACTION_FLAG_EXHAUSTED) != 0) {
            // Keep collapse / exhausted / stand-up animation in full control of the head
            return;
        }
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (modelData != null) {
            float pitch = MinigunLlamaRendererSupport.clampHeadPitch(modelData.headPitch());
            // Use absolute rotation assignment so GeckoLib's markRotationAsChanged() never accumulates across frames
            if (MinigunLlamaRendererSupport.shouldSpinFullBodyWithHead(flags)) {
                // During spinup/firing, weapon controller just wrote fresh recoil pitch; body rotates as full turret
                float recoilPitchRad = Mth.clamp(head.getRotX(), -0.25f, 0.25f);
                head.setRotY(0.0f);
                head.setRotX(recoilPitchRad + pitch * Mth.DEG_TO_RAD);
                head.setRotZ(0.0f);
            } else {
                float yaw = MinigunLlamaRendererSupport.clampHeadYaw(modelData.netHeadYaw());
                head.setRotY(yaw * Mth.DEG_TO_RAD);
                head.setRotX(pitch * Mth.DEG_TO_RAD);
                head.setRotZ(0.0f);
            }
        }
    }
}
