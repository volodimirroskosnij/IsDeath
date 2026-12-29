package io.github.volodimirroskosnij.isdeath.client.render.cow;

import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Cow;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for all 10 poor village Guardian Cow variants ("Покровитель").
 * Dynamically selects {@code cow_guardian_0..9.png} per entity instance.
 */
public final class CowGuardianGeoRenderer extends GeoReplacedEntityRenderer<Cow, CowGuardianGeoAnimatable> {

    public CowGuardianGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new CowGuardianGeoModel(), new CowGuardianGeoAnimatable());
        this.shadowRadius = 0.7f;
    }

    @Override
    public ResourceLocation getTextureLocation(CowGuardianGeoAnimatable animatable) {
        Cow entity = this.currentEntity;
        int variant = entity != null ? SektantCowModule.getVisualGuardianVariant(entity) : 0;
        return SektantCowRendererSupport.getGuardianTexture(variant);
    }
}
