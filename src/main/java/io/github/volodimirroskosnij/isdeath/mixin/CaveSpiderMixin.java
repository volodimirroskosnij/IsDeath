package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.CaveSpider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CaveSpider.class)
public abstract class CaveSpiderMixin {

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void isdeath$handleCustomCaveSpiderAttack(Entity target, CallbackInfoReturnable<Boolean> cir) {
        CaveSpider self = (CaveSpider) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            Boolean result = module.handleCustomCaveSpiderAttack(self, target);
            if (result != null) {
                cir.setReturnValue(result);
            }
        }
    }

    @Inject(method = "getStandingEyeHeight", at = @At("RETURN"), cancellable = true)
    private void isdeath$scaleCaveSpiderEyeHeight(
            Pose pose,
            EntityDimensions dimensions,
            CallbackInfoReturnable<Float> cir
    ) {
        CaveSpider self = (CaveSpider) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            float scale = module.getHeightScale(self);
            if (scale != 1.0f) {
                cir.setReturnValue(cir.getReturnValueF() * scale);
            }
        }
    }
}
