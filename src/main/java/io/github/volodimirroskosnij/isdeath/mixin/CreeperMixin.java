package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Creeper.class)
public abstract class CreeperMixin {

    @Inject(method = "setSwellDir", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockSilenceCreeperSwell(int state, CallbackInfo ci) {
        if (state > 0 && SilenceCreeperModule.isSilenceCreeper((Creeper) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "ignite", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockSilenceCreeperIgnite(CallbackInfo ci) {
        if (SilenceCreeperModule.isSilenceCreeper((Creeper) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "isIgnited", at = @At("HEAD"), cancellable = true)
    private void isdeath$suppressSilenceCreeperIgnitedFlag(CallbackInfoReturnable<Boolean> cir) {
        if (SilenceCreeperModule.isSilenceCreeper((Creeper) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "thunderHit", at = @At("HEAD"), cancellable = true)
    private void isdeath$preventSilenceCreeperCharging(
            ServerLevel level,
            LightningBolt lightning,
            CallbackInfo ci
    ) {
        if (SilenceCreeperModule.isSilenceCreeper((Creeper) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockSilenceCreeperFlintInteract(
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (SilenceCreeperModule.isSilenceCreeper((Creeper) (Object) this)) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }
}
