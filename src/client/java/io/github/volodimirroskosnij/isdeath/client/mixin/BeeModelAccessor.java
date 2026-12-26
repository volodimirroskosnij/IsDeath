package io.github.volodimirroskosnij.isdeath.client.mixin;

import net.minecraft.client.model.BeeModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the animated {@code bone} root pivot of {@link BeeModel} so saddle accessories
 * move, bob, and tilt in exact lockstep with Pufik Bee's body.
 */
@Mixin(BeeModel.class)
public interface BeeModelAccessor {

    @Accessor("bone")
    ModelPart isdeath$getBone();
}
