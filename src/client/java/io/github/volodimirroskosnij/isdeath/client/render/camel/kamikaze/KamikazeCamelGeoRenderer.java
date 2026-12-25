package io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.camel.Camel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * GeckoLib 4 renderer for Kamikaze Camel with full-bright emissive crimson eyes and detonator LEDs
 * powered by {@link AutoGlowingGeoLayer} ({@code kamikaze_camel_glowmask.png}).
 */
public final class KamikazeCamelGeoRenderer extends GeoReplacedEntityRenderer<Camel, KamikazeCamelGeoAnimatable> {

    public KamikazeCamelGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new KamikazeCamelGeoModel(), new KamikazeCamelGeoAnimatable());
        this.shadowRadius = 0.7f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
