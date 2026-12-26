package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.monster.Zombie;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Emissive GeckoLib render layer illuminating the Mole miner's headlamp bulb across all 3 outfit variants.
 */
public final class MoleHeadlampGeoLayer extends GeoRenderLayer<MoleZombieGeoAnimatable> {

    private static final RenderType HEADLAMP_GLOW =
            RenderType.eyes(MoleRendererSupport.HEADLAMP_GLOW_TEXTURE);

    private final MoleZombieGeoRenderer moleRenderer;

    public MoleHeadlampGeoLayer(MoleZombieGeoRenderer renderer) {
        super(renderer);
        this.moleRenderer = renderer;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MoleZombieGeoAnimatable animatable,
            BakedGeoModel bakedModel,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        Zombie zombie = this.moleRenderer.getCurrentEntity();
        if (zombie == null || zombie.isInvisible()) {
            return;
        }
        getRenderer().reRender(
                bakedModel,
                poseStack,
                bufferSource,
                animatable,
                HEADLAMP_GLOW,
                bufferSource.getBuffer(HEADLAMP_GLOW),
                partialTick,
                LightTexture.FULL_SKY,
                OverlayTexture.NO_OVERLAY,
                1.0f,
                1.0f,
                1.0f,
                1.0f
        );
    }
}
