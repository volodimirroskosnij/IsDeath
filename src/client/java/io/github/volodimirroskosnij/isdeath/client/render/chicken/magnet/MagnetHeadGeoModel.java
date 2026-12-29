package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * GeckoLib 4 model resolving the dedicated cozy head-perched Red &amp; Blue 3D models
 * ({@code magnet_chicken_head_red.geo.json} / {@code magnet_chicken_head_blue.geo.json}).
 */
public final class MagnetHeadGeoModel extends GeoModel<MagnetHeadGeoAnimatable> {

    @Override
    public ResourceLocation getModelResource(MagnetHeadGeoAnimatable animatable) {
        return MagnetChickenRendererSupport.getHeadModel(animatable.getPole());
    }

    @Override
    public ResourceLocation getTextureResource(MagnetHeadGeoAnimatable animatable) {
        return MagnetChickenRendererSupport.getTexture(animatable.getPole());
    }

    @Override
    public ResourceLocation getAnimationResource(MagnetHeadGeoAnimatable animatable) {
        return MagnetChickenRendererSupport.ANIMATIONS;
    }
}
