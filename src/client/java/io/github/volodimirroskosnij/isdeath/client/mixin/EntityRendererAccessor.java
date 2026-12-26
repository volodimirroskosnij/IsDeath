package io.github.volodimirroskosnij.isdeath.client.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link EntityRenderer#shadowRadius} so scaled mob modules render proportional ground shadows.
 */
@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {

    @Accessor("shadowRadius")
    float isdeath$getShadowRadius();

    @Accessor("shadowRadius")
    void isdeath$setShadowRadius(float shadowRadius);
}
