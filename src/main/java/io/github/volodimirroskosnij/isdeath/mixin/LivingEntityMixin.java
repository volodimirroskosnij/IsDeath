package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin implements IsDeathLivingData {

    @Unique
    private static final String ISDEATH_NBT_TOTEM_BANNED = "isdeath_totem_banned";

    @Unique
    private static final String ISDEATH_NBT_LETHAL_POISON_TICKS = "isdeath_lethal_poison_ticks";

    @Unique
    private boolean isdeath$cleanedUp;

    @Unique
    private boolean isdeath$permanentlyRemoved;

    @Unique
    private boolean isdeath$totemBanned;

    @Unique
    private int isdeath$lethalPoisonTicks;

    @Override
    public boolean isdeath$isTotemBanned() {
        return this.isdeath$totemBanned;
    }

    @Override
    public void isdeath$setTotemBanned(boolean banned) {
        this.isdeath$totemBanned = banned;
    }

    @Override
    public boolean isdeath$hasLethalPoison() {
        return this.isdeath$lethalPoisonTicks > 0;
    }

    @Override
    public void isdeath$setLethalPoisonTicks(int ticks) {
        this.isdeath$lethalPoisonTicks = Math.max(0, ticks);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void isdeath$saveLivingData(CompoundTag tag, CallbackInfo ci) {
        if (this.isdeath$totemBanned) {
            tag.putBoolean(ISDEATH_NBT_TOTEM_BANNED, true);
        }
        if (this.isdeath$lethalPoisonTicks > 0) {
            tag.putInt(ISDEATH_NBT_LETHAL_POISON_TICKS, this.isdeath$lethalPoisonTicks);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void isdeath$readLivingData(CompoundTag tag, CallbackInfo ci) {
        this.isdeath$totemBanned = tag.getBoolean(ISDEATH_NBT_TOTEM_BANNED);
        this.isdeath$lethalPoisonTicks = Math.max(0, tag.getInt(ISDEATH_NBT_LETHAL_POISON_TICKS));
    }

    @Inject(method = "baseTick", at = @At("TAIL"))
    private void isdeath$tickLethalPoison(CallbackInfo ci) {
        if (this.isdeath$lethalPoisonTicks > 0) {
            LivingEntity self = (LivingEntity) (Object) this;
            if (!self.level().isClientSide) {
                if (!self.hasEffect(MobEffects.POISON)) {
                    this.isdeath$lethalPoisonTicks = 0;
                } else {
                    this.isdeath$lethalPoisonTicks--;
                }
            }
        }
    }

    @Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlCustomEffects(
            MobEffectInstance effectInstance,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToAllEffects(mob)) {
                cir.setReturnValue(false);
                return;
            }
        }
        if (this.isdeath$totemBanned && TotemBlessingService.isTotemBlessingEffect(effectInstance)) {
            cir.setReturnValue(false);
            return;
        }
        if (effectInstance != null
                && effectInstance.getEffect() == MobEffects.POISON
                && (TinyBeeController.isBypassingUndeadPoisonImmunity()
                || MinminSpiderController.isBypassingPoisonImmunity())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isAffectedByPotions", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlPotionImmunity(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToAllEffects(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(
            method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void isdeath$blockDirectEffectApplication(
            MobEffectInstance effectInstance,
            Entity source,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToAllEffects(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "forceAddEffect", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockForcedEffectApplication(
            MobEffectInstance effectInstance,
            Entity source,
            CallbackInfo ci
    ) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToAllEffects(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "setArrowCount", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockStuckArrows(int count, CallbackInfo ci) {
        if (count > 0 && (Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "setStingerCount", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockStuckStingers(int count, CallbackInfo ci) {
        if (count > 0 && (Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
    private void isdeath$handleTotemBlessingAndBan(
            DamageSource source,
            CallbackInfoReturnable<Boolean> cir
    ) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide) {
            return;
        }
        if (self instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.onInterceptLethalDamage(mob, source)) {
                cir.setReturnValue(true);
                return;
            }
        }
        Boolean handled = TotemBlessingService.tryConsumeTotemProtection(self, source);
        if (handled != null) {
            cir.setReturnValue(handled);
        }
    }

    @Inject(method = "shouldDropLoot", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlAllLootDrops(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            if (PhantomChickenManager.isPhantom(mob)) {
                cir.setReturnValue(false);
                return;
            }
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.preventsAllDrops(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "shouldDropExperience", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlExperienceDrops(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            if (PhantomChickenManager.isPhantom(mob)) {
                cir.setReturnValue(false);
                return;
            }
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.preventsAllDrops(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"), cancellable = true)
    private void isdeath$cancelAllDeathLoot(DamageSource source, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            if (PhantomChickenManager.isPhantom(mob)) {
                ci.cancel();
                return;
            }
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.preventsAllDrops(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "dropEquipment", at = @At("TAIL"))
    private void isdeath$dropModuleEquipment(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && !mob.level().isClientSide) {
            if (PhantomChickenManager.isPhantom(mob)) {
                return;
            }
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.preventsAllDrops(mob)) {
                module.onDropEquipment(mob);
            }
        }
    }

    @Inject(method = "dropExperience", at = @At("HEAD"), cancellable = true)
    private void isdeath$cancelAllDeathExperience(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            if (PhantomChickenManager.isPhantom(mob)) {
                ci.cancel();
                return;
            }
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.preventsAllDrops(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void isdeath$interceptHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide && FreakCatVictimTracker.isVictimProtectedInCutscene(self)) {
            cir.setReturnValue(false);
            return;
        }
        if ((Object) this instanceof Mob mob && !mob.level().isClientSide) {
            if (PhantomChickenManager.isPhantom(mob)) {
                PhantomChickenManager.vanishPhantom(mob);
                cir.setReturnValue(false);
                return;
            }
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
        if (MinminSpiderController.isSuppressingBiteKnockback()) {
            ci.cancel();
            return;
        }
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

    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
    private void isdeath$skipPushEntitiesWhenUnpushable(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.isPushableByEntities(mob)) {
                ci.cancel();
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

    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void isdeath$allowWalkingOnAnyFluid(FluidState fluidState, CallbackInfoReturnable<Boolean> cir) {
        if (fluidState != null && !fluidState.isEmpty() && (Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.canWalkOnAnyFluid(mob)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "playHurtSound", at = @At("HEAD"), cancellable = true)
    private void isdeath$playCustomHurtSound(DamageSource source, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.playCustomHurtSound(mob, source)) {
                ci.cancel();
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
        isdeath$notifyPermanentRemoval(source);
        isdeath$cleanupActiveModule();
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void isdeath$cleanupOnRemove(Entity.RemovalReason reason, CallbackInfo ci) {
        if (reason != null && reason.shouldDestroy()) {
            isdeath$notifyPermanentRemoval(null);
        }
        isdeath$cleanupActiveModule();
    }

    @Unique
    private void isdeath$notifyPermanentRemoval(DamageSource deathSource) {
        if (this.isdeath$permanentlyRemoved) {
            return;
        }
        if ((Object) this instanceof Mob mob && mob instanceof IsDeathMobData data && !mob.level().isClientSide) {
            this.isdeath$permanentlyRemoved = true;
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                module.onPermanentRemoval(mob, data.isdeath$getModuleState(), deathSource);
            }
        }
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
