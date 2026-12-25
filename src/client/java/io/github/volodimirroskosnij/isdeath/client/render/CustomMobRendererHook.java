package io.github.volodimirroskosnij.isdeath.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Polymorphic extension point implemented by entity renderer mixins so {@code LivingEntityRendererMixin}
 * stays mob-agnostic as new custom mob models and GeckoLib renderers are added.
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

    /**
     * Returns an alternative vanilla {@link EntityModel} to swap in for the duration of a single render call,
     * or {@code null} to keep the renderer's default model.
     */
    @Nullable
    default EntityModel<?> isdeath$getReplacementModel(LivingEntity entity) {
        return null;
    }
}
