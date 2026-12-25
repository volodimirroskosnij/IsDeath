package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camel.class)
public abstract class CamelMixin {

    @Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
    private void isdeath$overrideVanillaCamelBrain(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.overridesVanillaBrain(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockCamelInteract(
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }

    @Inject(method = "openCustomInventoryScreen", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockCamelInventory(Player player, CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "isFood", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockCamelFood(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canMate", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockCamelMating(Animal other, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "refuseToMove", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlRefuseToMove(CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.overridesRefuseToMove(self)) {
            cir.setReturnValue(false);
        }
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/animal/camel/Camel;standUpInstantly()V"
            )
    )
    private void isdeath$controlWaterAutoStandUp(Camel self) {
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsWaterStandUp(self)) {
            return;
        }
        self.standUpInstantly();
    }
}
