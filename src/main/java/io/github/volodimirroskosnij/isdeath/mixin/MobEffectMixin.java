package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEffect.class)
public abstract class MobEffectMixin {

    @Inject(method = "applyEffectTick", at = @At("HEAD"), cancellable = true)
    private void isdeath$allowLethalMinminPoison(LivingEntity entity, int amplifier, CallbackInfo ci) {
        if ((Object) this == MobEffects.POISON
                && entity instanceof IsDeathLivingData data
                && data.isdeath$hasLethalPoison()
                && entity.isAlive()
                && entity.getHealth() <= 1.0f) {
            entity.hurt(entity.damageSources().magic(), 1.0f);
            ci.cancel();
        }
    }
}
