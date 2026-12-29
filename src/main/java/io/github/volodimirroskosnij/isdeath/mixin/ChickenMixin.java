package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenMath;
import net.minecraft.world.entity.animal.Chicken;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Chicken.class)
public abstract class ChickenMixin {

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void isdeath$preventPhantomAndMagnetEggLaying(CallbackInfo ci) {
        Chicken self = (Chicken) (Object) this;
        if (!self.level().isClientSide && self.eggTime <= 2) {
            if (PhantomChickenManager.isPhantom(self)) {
                self.eggTime = PhantomChickenMath.PHANTOM_CHICKEN_MIN_EGG_TIME;
            } else if (MagnetChickenModule.isMagnetChicken(self)) {
                self.eggTime = MagnetChickenMath.SUPPRESSED_EGG_TIME;
            }
        }
    }
}
