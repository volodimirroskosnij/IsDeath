package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Bee.class)
public abstract class BeeMixin {

    @Inject(method = "setHasStung", at = @At("HEAD"), cancellable = true)
    private void isdeath$preventStingLoss(boolean hasStung, CallbackInfo ci) {
        if (!hasStung) {
            return;
        }
        Bee self = (Bee) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsBeeStingLoss(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "wantsToEnterHive", at = @At("HEAD"), cancellable = true)
    private void isdeath$preventHiveEntry(CallbackInfoReturnable<Boolean> cir) {
        Bee self = (Bee) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsBeeHiveEntry(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setRemainingPersistentAngerTime", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockPeacefulAnger(int time, CallbackInfo ci) {
        if (time <= 0) {
            return;
        }
        Bee self = (Bee) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksTargetAcquisition(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void isdeath$customBeeAttack(Entity target, CallbackInfoReturnable<Boolean> cir) {
        Bee self = (Bee) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            Boolean handled = module.handleCustomBeeAttack(self, target);
            if (handled != null) {
                cir.setReturnValue(handled);
            }
        }
    }
}
