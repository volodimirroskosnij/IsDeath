package io.github.volodimirroskosnij.isdeath.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link LivingEntity#jumping} for server/client ridden flying mount vertical lift control.
 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

    @Accessor("jumping")
    boolean isdeath$isJumping();
}
