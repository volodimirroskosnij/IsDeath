package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Zombie.class)
public abstract class ZombieMixin {

    @Inject(method = "convertsInWater", at = @At("HEAD"), cancellable = true)
    private void isdeath$preventDrownedConversion(CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsDrownedConversion(self)) {
            cir.setReturnValue(false);
        }
    }
}
