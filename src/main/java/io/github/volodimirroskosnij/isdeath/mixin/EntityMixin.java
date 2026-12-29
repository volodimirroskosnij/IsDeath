package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlImpulsePush(double x, double y, double z, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isImmuneToKnockback(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlCollisionPush(Entity other, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.isPushableByEntities(mob)) {
                ci.cancel();
            }
        }
    }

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

    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void isdeath$suppressStepSound(BlockPos pos, BlockState state, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.preventsStepSound(mob)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "isSilent", at = @At("HEAD"), cancellable = true)
    private void isdeath$enforceCompleteSilence(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isCompletelySilent(mob)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "isInvisible", at = @At("HEAD"), cancellable = true)
    private void isdeath$enforceHiddenInvisibility(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void isdeath$enforceHiddenInvisibilityToPlayer(Player player, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "displayFireAnimation", at = @At("HEAD"), cancellable = true)
    private void isdeath$hideFireAnimation(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true)
    private void isdeath$hideGlowingOutline(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "canSpawnSprintParticle", at = @At("HEAD"), cancellable = true)
    private void isdeath$hideSprintParticles(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "doWaterSplashEffect", at = @At("HEAD"), cancellable = true)
    private void isdeath$suppressWaterSplashEffect(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && (module.hidesVisualPresence(mob) || module.isCompletelySilent(mob))) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlDamageSourceInvulnerability(
            DamageSource source,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.isInvulnerableToDamageSource(mob, source)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "shouldRenderAtSqrDistance", at = @At("HEAD"), cancellable = true)
    private void isdeath$enforceMinRenderDistance(double distSqr, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null) {
                double minDist = module.getMinRenderDistance(mob);
                if (minDist > 0.0) {
                    double scaled = minDist * Entity.getViewScale();
                    if (distSqr < scaled * scaled) {
                        cir.setReturnValue(true);
                    }
                }
            }
        }
    }

    @Inject(method = "getDimensions", at = @At("RETURN"), cancellable = true)
    private void isdeath$scaleDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getVisualModule(mob);
            if (module != null) {
                float w = module.getWidthScale(mob);
                float h = module.getHeightScale(mob);
                if (w != 1.0f || h != 1.0f) {
                    cir.setReturnValue(cir.getReturnValue().scale(w, h));
                }
            }
        }
    }

    @Inject(method = "getPassengersRidingOffset", at = @At("RETURN"), cancellable = true)
    private void isdeath$adjustPassengersRidingOffset(CallbackInfoReturnable<Double> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                double vanilla = cir.getReturnValueD();
                double adjusted = module.adjustPassengersRidingOffset(mob, vanilla);
                if (adjusted != vanilla) {
                    cir.setReturnValue(adjusted);
                }
            }
        }
    }

    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlPassengerAcceptance(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && !module.canAcceptPassenger(mob, passenger)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "interactAt", at = @At("HEAD"), cancellable = true)
    private void isdeath$handleModuleInteractAt(
            Player player,
            Vec3 hitPos,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                InteractionResult result = module.onPlayerInteractAt(mob, player, hitPos, hand);
                if (result != null) {
                    if (result.consumesAction()) {
                        mob.gameEvent(GameEvent.ENTITY_INTERACT, player);
                    }
                    cir.setReturnValue(result);
                }
            }
        }
    }

    @Inject(method = "thunderHit", at = @At("HEAD"), cancellable = true)
    private void isdeath$handleLightningStrike(ServerLevel level, LightningBolt lightning, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.onStruckByLightning(mob, level, lightning)) {
                ci.cancel();
            }
        } else if ((Object) this instanceof ServerPlayer player) {
            MagnetHeadManager.onPlayerStruckByLightning(player);
        }
    }

    @Inject(
            method = "onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V",
            at = @At("TAIL")
    )
    private void isdeath$refreshDimensionsOnModuleSync(EntityDataAccessor<?> key, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && mob instanceof IsDeathMobData data) {
            data.isdeath$onSyncedDataUpdated(mob, key);
        }
    }
}
