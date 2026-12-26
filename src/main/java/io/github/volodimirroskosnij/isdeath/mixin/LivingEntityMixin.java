package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Unique
    private boolean isdeath$cleanedUp;

    @Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
    private void isdeath$allowTinyBeeUndeadPoison(
            MobEffectInstance effectInstance,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (effectInstance != null
                && effectInstance.getEffect() == MobEffects.POISON
                && TinyBeeController.isBypassingUndeadPoisonImmunity()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void isdeath$interceptHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob && !mob.level().isClientSide) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                Boolean handled = module.interceptHurt(mob, source, amount);
                if (handled != null) {
                    cir.setReturnValue(handled);
                }
            }
        }
    }

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"), cancellable = true)
    private void isdeath$adjustIncomingDamageAfterMagic(
            DamageSource source,
            float amount,
            CallbackInfoReturnable<Float> cir
    ) {
        if ((Object) this instanceof Mob mob && !mob.level().isClientSide) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                float vanilla = cir.getReturnValueF();
                float adjusted = module.adjustIncomingDamageAfterMagic(mob, source, vanilla);
                if (adjusted != vanilla) {
                    cir.setReturnValue(adjusted);
                }
            }
        }
    }

    @Inject(method = "knockback", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlKnockbackImmunity(double strength, double x, double z, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToKnockback(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlEntityPushable(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.isPushableByEntities(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "canBreatheUnderwater", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlDrowningImmunity(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToDrowning(mob)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
    private void isdeath$preventFallDamage(
            float fallDistance,
            float multiplier,
            DamageSource source,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.preventsFallDamage(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlGroundJump(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.canJumpFromGround(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "jumpInLiquid", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlLiquidJump(TagKey<Fluid> fluidTag, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.canSwimInLiquid(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "isAffectedByFluids", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlFluidTravelPhysics(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.ignoresFluidMovementAndPush(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "canFreeze", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlPowderSnowFreeze(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToPowderSnowFreezeAndSlow(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "maxUpStep", at = @At("RETURN"), cancellable = true)
    private void isdeath$adjustMaxUpStep(CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                float vanilla = cir.getReturnValueF();
                float adjusted = module.adjustMaxUpStep(mob, vanilla);
                if (adjusted != vanilla) {
                    cir.setReturnValue(adjusted);
                }
            }
        }
    }

    @Inject(method = "tickRidden", at = @At("HEAD"))
    private void isdeath$tickRiddenMount(Player rider, Vec3 travelVector, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                module.tickRiddenMount(mob, rider, travelVector);
            }
        }
    }

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void isdeath$handleRiddenTravel(Vec3 travelVector, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && mob.isVehicle()
                && mob.getControllingPassenger() instanceof Player rider) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.handleRiddenTravel(mob, rider, travelVector)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void isdeath$cleanupOnDeath(DamageSource source, CallbackInfo ci) {
        isdeath$cleanupActiveModule();
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void isdeath$cleanupOnRemove(Entity.RemovalReason reason, CallbackInfo ci) {
        isdeath$cleanupActiveModule();
    }

    @Unique
    private void isdeath$cleanupActiveModule() {
        if (this.isdeath$cleanedUp) {
            return;
        }
        if ((Object) this instanceof Mob mob && mob instanceof IsDeathMobData data && !mob.level().isClientSide) {
            this.isdeath$cleanedUp = true;
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                module.onCleanup(mob, data.isdeath$getModuleState());
            }
        }
    }
}
