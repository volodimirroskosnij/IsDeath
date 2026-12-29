package io.github.volodimirroskosnij.isdeath.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link LivingEntity#jumping} for ridden flying mounts and {@link LivingEntity#lastHurt}
 * for zero-invulnerability-tick micro-damage bites.
 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

    @Accessor("jumping")
    boolean isdeath$isJumping();

    @Accessor("lastHurt")
    float isdeath$getLastHurt();

    @Accessor("lastHurt")
    void isdeath$setLastHurt(float lastHurt);
}
