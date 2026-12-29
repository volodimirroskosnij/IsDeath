package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Animal.class)
public abstract class AnimalMixin {

    @Inject(method = "isFood", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlBreedingFood(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Animal self = (Animal) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsBreeding(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canFallInLove", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlCanFallInLove(CallbackInfoReturnable<Boolean> cir) {
        Animal self = (Animal) (Object) this;
        if (PhantomChickenManager.isPhantom(self)) {
            cir.setReturnValue(false);
            return;
        }
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsBreeding(self)) {
            cir.setReturnValue(false);
        }
    }
}
