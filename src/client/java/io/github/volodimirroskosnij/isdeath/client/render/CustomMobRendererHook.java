package io.github.volodimirroskosnij.isdeath.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Polymorphic extension point implemented by entity renderer mixins so {@code LivingEntityRendererMixin}
 * stays mob-agnostic as new GeckoLib or custom mob renderers are added.
 */
public interface CustomMobRendererHook {

    /**
     * Attempts to fully render {@code entity} via a custom renderer (e.g. GeckoLib).
     *
     * @return {@code true} if rendering was handled and vanilla {@code LivingEntityRenderer.render} should be cancelled.
     */
    default boolean isdeath$tryCustomRender(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        return false;
    }
}
