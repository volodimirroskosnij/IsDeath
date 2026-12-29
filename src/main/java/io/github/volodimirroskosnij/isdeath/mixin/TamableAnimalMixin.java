package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TamableAnimal.class)
public abstract class TamableAnimalMixin {

    @Inject(method = "canBeLeashed", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlTamableLeashing(Player player, CallbackInfoReturnable<Boolean> cir) {
        TamableAnimal self = (TamableAnimal) (Object) this;
        if (PhantomChickenManager.isPhantom(self)) {
            cir.setReturnValue(false);
            return;
        }
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(false);
        }
    }
}
