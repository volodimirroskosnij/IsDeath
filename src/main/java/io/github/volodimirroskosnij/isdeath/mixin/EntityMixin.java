package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlFluidCurrentPush(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.ignoresFluidMovementAndPush(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "fireImmune", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlFireAndLavaImmunity(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToFireAndLava(mob)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "onInsideBubbleColumn", at = @At("HEAD"), cancellable = true)
    private void isdeath$ignoreInsideBubbleColumn(boolean downward, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.ignoresFluidMovementAndPush(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "onAboveBubbleCol", at = @At("HEAD"), cancellable = true)
    private void isdeath$ignoreAboveBubbleColumn(boolean downward, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.ignoresFluidMovementAndPush(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void isdeath$ignorePowderSnowSlowdown(BlockState state, Vec3 motionMultiplier, CallbackInfo ci) {
        if (state.is(Blocks.POWDER_SNOW) && (Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToPowderSnowFreezeAndSlow(mob)) {
                ci.cancel();
            }
        }
    }
}
