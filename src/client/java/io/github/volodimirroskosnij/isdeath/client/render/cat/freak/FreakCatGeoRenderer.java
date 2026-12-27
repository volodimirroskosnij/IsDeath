package io.github.volodimirroskosnij.isdeath.client.render.cat.freak;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Cat;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for {@code freak_cat} during its 4-phase execution cutscene, dynamically
 * sampling the cat's exact live vanilla skin ({@link Cat#getResourceLocation()}).
 */
public final class FreakCatGeoRenderer extends GeoReplacedEntityRenderer<Cat, FreakCatGeoAnimatable> {

    public FreakCatGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new FreakCatGeoModel(), new FreakCatGeoAnimatable());
        this.shadowRadius = 0.45f;
    }

    @Override
    public ResourceLocation getTextureLocation(FreakCatGeoAnimatable animatable) {
        Cat entity = this.currentEntity;
        return entity != null ? entity.getResourceLocation() : FreakCatRendererSupport.DEFAULT_TEXTURE;
    }
}
