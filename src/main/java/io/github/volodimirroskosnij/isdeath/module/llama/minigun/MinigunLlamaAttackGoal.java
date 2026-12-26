package io.github.volodimirroskosnij.isdeath.module.llama.minigun;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.horse.Llama;

/**
 * Relentless pursuit, barrel spin-up, and continuous rapid-fire Gatling spit barrage goal
 * for {@link MinigunLlamaModule}. Fires until the provocateur dies, pausing for a 10-second
 * collapsed rest every 100 shots.
 */
public final class MinigunLlamaAttackGoal extends Goal {

    private static final double FIRE_RANGE = 26.0;
    private static final double PREFERRED_STANDOFF_SQR = 64.0;
    private static final double CHASE_SPEED = 1.15;
    private static final int LOST_SIGHT_SPINDOWN_TICKS = 15;

    private final Llama llama;
    private int spinupProgress;
    private int fireCooldown;
    private int unseenTicks;
    private int repathTicks;
    private int shotCounter;
    private int losCheckTicks;
    private boolean cachedCanSee;
    private int cachedTargetId = -1;

    public MinigunLlamaAttackGoal(Llama llama) {
        this.llama = llama;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return !MinigunLlamaModule.isExhausted(this.llama)
                && LlamaModule.isValidRetaliationTarget(this.llama, this.llama.getTarget());
    }

    @Override
    public boolean canContinueToUse() {
        return !MinigunLlamaModule.isExhausted(this.llama)
                && LlamaModule.isValidRetaliationTarget(this.llama, this.llama.getTarget());
    }

    @Override
    public void start() {
        this.spinupProgress = 0;
        this.fireCooldown = 0;
        this.unseenTicks = 0;
        this.repathTicks = 0;
        this.shotCounter = 0;
        this.losCheckTicks = 0;
        this.cachedCanSee = false;
        this.cachedTargetId = -1;
        this.llama.setAggressive(true);
    }

    @Override
    public void stop() {
        this.spinupProgress = 0;
        this.fireCooldown = 0;
        this.unseenTicks = 0;
        this.llama.setAggressive(false);
        this.llama.getNavigation().stop();
        if (this.llama instanceof IsDeathMobData data) {
            int exhaustedTicks = MinigunLlamaController.getExhaustedTicks(data.isdeath$getModuleState());
            MinigunLlamaController.syncExhaustionState(this.llama, exhaustedTicks);
        } else {
            MinigunLlamaController.setActionState(this.llama, false, false, false);
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (MinigunLlamaModule.isExhausted(this.llama)) {
            stop();
            return;
        }
        LivingEntity target = this.llama.getTarget();
        if (!LlamaModule.isValidRetaliationTarget(this.llama, target)
                || !(this.llama.level() instanceof ServerLevel level)) {
            this.llama.setTarget(null);
            stop();
            return;
        }

        double distSqr = this.llama.distanceToSqr(target);
        if (this.cachedTargetId != target.getId() || --this.losCheckTicks <= 0) {
            this.cachedTargetId = target.getId();
            this.losCheckTicks = 2;
            this.cachedCanSee = this.llama.getSensing().hasLineOfSight(target);
        }
        boolean canSee = this.cachedCanSee;
        if (canSee) {
            this.unseenTicks = 0;
        } else {
            this.unseenTicks++;
        }

        // Rotate ENTIRE body + head + pitch smoothly toward provocateur as one unified turret (no LookControl conflict)
        double dx = target.getX() - this.llama.getX();
        double dy = target.getY(0.5) - this.llama.getEyeY();
        double dz = target.getZ() - this.llama.getZ();
        double horizSqr = dx * dx + dz * dz;
        if (horizSqr > 1e-4) {
            float desiredYaw = Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0f);
            float smoothYaw = Mth.wrapDegrees(Mth.rotLerp(0.32f, this.llama.yHeadRot, desiredYaw));
            this.llama.setYRot(smoothYaw);
            this.llama.yBodyRot = smoothYaw;
            this.llama.setYHeadRot(smoothYaw);
            float desiredPitch = (float) -(Mth.atan2(dy, Math.sqrt(horizSqr)) * Mth.RAD_TO_DEG);
            this.llama.setXRot(Mth.clamp(desiredPitch, -30.0f, 30.0f));
        }

        // Chase if out of range or obstructed; brace in place when firing within optimal standoff
        if (!canSee || distSqr > FIRE_RANGE * FIRE_RANGE * 0.65) {
            if (--this.repathTicks <= 0) {
                this.repathTicks = 10;
                this.llama.getNavigation().moveTo(target, CHASE_SPEED);
            }
        } else if (distSqr <= PREFERRED_STANDOFF_SQR) {
            this.llama.getNavigation().stop();
        }

        if (!canSee || distSqr > FIRE_RANGE * FIRE_RANGE) {
            if (this.unseenTicks > LOST_SIGHT_SPINDOWN_TICKS) {
                this.spinupProgress = Math.max(0, this.spinupProgress - 2);
                MinigunLlamaController.setActionState(this.llama, this.spinupProgress > 0, false, false);
            }
            return;
        }

        // Phase 1: Spin up the 6-barrel rotary cluster
        if (this.spinupProgress < MinigunLlamaController.SPINUP_TICKS) {
            if (this.spinupProgress == 0) {
                level.playSound(null, this.llama.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
                        SoundSource.HOSTILE, 0.7f, 1.55f);
            }
            this.spinupProgress++;
            MinigunLlamaController.setActionState(this.llama, true, false, false);
            return;
        }

        // Phase 2: Continuous rapid-fire Gatling spit barrage until target dies or 100 shots hit exhaustion!
        MinigunLlamaController.setActionState(this.llama, false, true, false);
        if (--this.fireCooldown <= 0) {
            this.fireCooldown = MinigunLlamaController.FIRE_INTERVAL_TICKS;
            MinigunLlamaController.fireMinigunSpit(level, this.llama, target, this.shotCounter++);
            if (this.llama instanceof IsDeathMobData data
                    && MinigunLlamaController.recordShotAndCheckExhaustion(level, this.llama, data.isdeath$getModuleState())) {
                stop();
            }
        }
    }
}
