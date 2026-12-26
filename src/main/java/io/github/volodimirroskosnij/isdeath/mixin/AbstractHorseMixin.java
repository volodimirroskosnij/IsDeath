package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractHorse.class)
public abstract class AbstractHorseMixin {

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlHorsePushable(CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && !module.isPushableByEntities(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isSaddleable", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlSaddleable(CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "equipSaddle", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlEquipSaddle(@Nullable SoundSource source, CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            ci.cancel();
        }
    }
}
