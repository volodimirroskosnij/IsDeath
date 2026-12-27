package io.github.volodimirroskosnij.isdeath.client.render.cat.freak;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * GeckoLib 4 model for {@link FreakCatGeoAnimatable} using the exact vanilla 64x32 Cat UV map
 * so all 11 vanilla Minecraft cat textures work seamlessly without custom texture files.
 */
public final class FreakCatGeoModel extends GeoModel<FreakCatGeoAnimatable> {

    @Override
    public ResourceLocation getModelResource(FreakCatGeoAnimatable animatable) {
        return FreakCatRendererSupport.MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(FreakCatGeoAnimatable animatable) {
        return FreakCatRendererSupport.DEFAULT_TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(FreakCatGeoAnimatable animatable) {
        return FreakCatRendererSupport.ANIMATIONS;
    }
}
