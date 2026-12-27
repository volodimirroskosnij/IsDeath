package io.github.volodimirroskosnij.isdeath.client.render.cow;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.Cow;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for the Sacred Cow ("Свята Корова") with full-bright emissive glowmask.
 */
public final class SacredCowGeoRenderer extends GeoReplacedEntityRenderer<Cow, SacredCowGeoAnimatable> {

    public SacredCowGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new SacredCowGeoModel(), new SacredCowGeoAnimatable());
        this.shadowRadius = 0.7f;
        addRenderLayer(new SacredCowGlowLayer(this));
    }
}
