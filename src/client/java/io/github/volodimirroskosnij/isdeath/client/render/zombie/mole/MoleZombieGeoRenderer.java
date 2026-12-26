package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.Zombie;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for Mole Zombie preserving all 3 deterministic UUID miner outfits,
 * the emissive headlamp glow layer, and the right-hand held pickaxe layer.
 */
public final class MoleZombieGeoRenderer extends GeoReplacedEntityRenderer<Zombie, MoleZombieGeoAnimatable> {

    public MoleZombieGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new MoleZombieGeoModel(), new MoleZombieGeoAnimatable());
        this.shadowRadius = 0.5f;
        addRenderLayer(new MoleHeadlampGeoLayer(this));
        addRenderLayer(new MoleHeldItemGeoLayer(this));
    }

    @Override
    public ResourceLocation getTextureLocation(MoleZombieGeoAnimatable animatable) {
        return this.currentEntity != null
                ? MoleRendererSupport.getTextureForUuid(this.currentEntity.getUUID())
                : MoleRendererSupport.DEFAULT_TEXTURE;
    }

    @Override
    public ResourceLocation getTextureLocation(Zombie entity) {
        return entity != null
                ? MoleRendererSupport.getTextureForUuid(entity.getUUID())
                : MoleRendererSupport.DEFAULT_TEXTURE;
    }
}
