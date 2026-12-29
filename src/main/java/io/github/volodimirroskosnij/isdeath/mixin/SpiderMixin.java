package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Spider.class)
public abstract class SpiderMixin {

    @Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
    private void isdeath$bypassSpiderPoisonImmunity(
            MobEffectInstance effectInstance,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (effectInstance != null
                && effectInstance.getEffect() == MobEffects.POISON
                && (MinminSpiderController.isBypassingPoisonImmunity()
                || TinyBeeController.isBypassingUndeadPoisonImmunity())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void isdeath$suppressSpiderStepSound(BlockPos pos, BlockState state, CallbackInfo ci) {
        Spider self = (Spider) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsStepSound(self)) {
            ci.cancel();
        }
    }
}
