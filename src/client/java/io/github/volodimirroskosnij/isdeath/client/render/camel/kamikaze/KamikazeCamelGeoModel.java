package io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.camel.Camel;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * GeckoLib 4 model definition for Kamikaze Camel ({@code kamikaze_camel.geo.json}, texture, and animations).
 */
public final class KamikazeCamelGeoModel extends GeoModel<KamikazeCamelGeoAnimatable> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/kamikaze_camel.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/camel/kamikaze_camel.png");
    private static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/kamikaze_camel.animation.json");

    @Override
    public ResourceLocation getModelResource(KamikazeCamelGeoAnimatable animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(KamikazeCamelGeoAnimatable animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(KamikazeCamelGeoAnimatable animatable) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(
            KamikazeCamelGeoAnimatable animatable,
            long instanceId,
            AnimationState<KamikazeCamelGeoAnimatable> animationState
    ) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head == null) {
            return;
        }
        Entity entity = animationState.getData(DataTickets.ENTITY);
        if (entity instanceof Camel camel
                && !KamikazeRendererSupport.shouldApplyHeadYaw(KamikazeRendererSupport.resolveVisualState(camel))) {
            return;
        }
        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        if (modelData != null) {
            float clampedYaw = KamikazeRendererSupport.clampHeadYaw(modelData.netHeadYaw());
            // Absolute assignment prevents GeckoLib's markRotationAsChanged() from accumulating across frames
            head.setRotY(clampedYaw * Mth.DEG_TO_RAD);
            head.setRotZ(0.0f);
        }
    }
}
