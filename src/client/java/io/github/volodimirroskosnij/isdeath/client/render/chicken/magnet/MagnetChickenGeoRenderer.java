package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.Chicken;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for world {@code magnet} Chickens at true {@code 0.5x} scale
 * (2x smaller than vanilla Chicken), switching cleanly between Red and Blue 3D models &amp; textures
 * and applying the golden enchantment shimmer overlay when lightning-charged.
 */
public final class MagnetChickenGeoRenderer
        extends GeoReplacedEntityRenderer<Chicken, MagnetChickenGeoAnimatable> {

    public MagnetChickenGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new MagnetChickenGeoModel(), new MagnetChickenGeoAnimatable());
        this.shadowRadius = 0.16f;
        withScale(MagnetChickenMath.SCALE);
        addRenderLayer(new MagnetGoldenGlintLayer(this));
    }

    @Override
    public void render(
            Chicken entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        this.animatable.setRenderPole(MagnetChickenModule.getPole(entity));
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }
}
