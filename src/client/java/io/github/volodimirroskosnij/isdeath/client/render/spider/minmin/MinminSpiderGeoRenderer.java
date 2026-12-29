package io.github.volodimirroskosnij.isdeath.client.render.spider.minmin;

import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderMath;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.monster.CaveSpider;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * GeckoLib 4 renderer for {@code minmin} Cave Spider at true {@code x0.10} Cave Spider scale
 * with full-bright emissive crimson eyes and venomous green glowmask ({@link AutoGlowingGeoLayer}).
 * Uses GeckoLib's native {@link #withScale(float)} so {@code scaleModelForRender} scales only on
 * the primary pass ({@code !isReRender}) and never double-scales the emissive glow layer.
 */
public final class MinminSpiderGeoRenderer extends GeoReplacedEntityRenderer<CaveSpider, MinminSpiderGeoAnimatable> {

    public MinminSpiderGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new MinminSpiderGeoModel(), new MinminSpiderGeoAnimatable());
        this.shadowRadius = MinminSpiderMath.GEO_RENDER_SCALE;
        withScale(MinminSpiderMath.GEO_RENDER_SCALE);
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
