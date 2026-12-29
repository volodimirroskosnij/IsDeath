package io.github.volodimirroskosnij.isdeath.module.creeper.silence;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;

/**
 * Throttled stalker movement goal for {@code silence} Creepers with distance-scaled A* repath
 * intervals, unreachable-target exponential backoff, close-range direct steering, and instant
 * zero-warning detonation.
 */
final class SilenceApproachAndDetonateGoal extends Goal {

    private final Creeper creeper;

    SilenceApproachAndDetonateGoal(Creeper creeper) {
        this.creeper = creeper;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = this.creeper.getTarget();
        return target instanceof Player player && SilenceCreeperController.isValidPlayerTarget(player);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = this.creeper.getTarget();
        if (!(target instanceof Player player) || !SilenceCreeperController.isValidPlayerTarget(player)) {
            return false;
        }
        return this.creeper.distanceToSqr(player) <= SilenceCreeperMath.FOLLOW_RANGE_SQR * 1.44;
    }

    @Override
    public void start() {
        SilenceRuntimeState runtime = SilenceCreeperController.getOrCreateRuntimeState(this.creeper);
        runtime.repathCooldown = 0;
        runtime.failedRepathBackoff = 0;
        runtime.hasLastTargetPos = false;
    }

    @Override
    public void stop() {
        this.creeper.getNavigation().stop();
        SilenceRuntimeState runtime = SilenceCreeperController.getOrCreateRuntimeState(this.creeper);
        runtime.repathCooldown = 0;
        runtime.failedRepathBackoff = 0;
        runtime.hasLastTargetPos = false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = this.creeper.getTarget();
        if (!(target instanceof Player player) || !SilenceCreeperController.isValidPlayerTarget(player)) {
            return;
        }
        if (!(this.creeper.level() instanceof ServerLevel level)) {
            return;
        }

        SilenceRuntimeState runtime = SilenceCreeperController.getOrCreateRuntimeState(this.creeper);
        if (runtime.detonated) {
            return;
        }

        this.creeper.getLookControl().setLookAt(player, 30.0f, 30.0f);

        double creeperCenterY = this.creeper.getY() + this.creeper.getBbHeight() * 0.5;
        double playerCenterY = player.getY() + player.getBbHeight() * 0.5;
        if (SilenceCreeperMath.isWithinDetonationRange(
                this.creeper.getX(), creeperCenterY, this.creeper.getZ(),
                player.getX(), playerCenterY, player.getZ())) {
            SilenceCreeperController.detonate(level, this.creeper, runtime);
            return;
        }

        double distSqr = this.creeper.distanceToSqr(player);
        if (distSqr <= SilenceCreeperMath.DIRECT_STEER_DIST_SQR
                && Math.abs(player.getY() - this.creeper.getY()) <= 1.0
                && this.creeper.hasLineOfSight(player)) {
            this.creeper.getMoveControl().setWantedPosition(
                    player.getX(), player.getY(), player.getZ(), SilenceCreeperMath.CHASE_SPEED_MODIFIER);
            return;
        }

        if (runtime.repathCooldown > 0) {
            runtime.repathCooldown--;
            return;
        }

        boolean targetMoved = !runtime.hasLastTargetPos
                || player.distanceToSqr(runtime.lastTargetX, runtime.lastTargetY, runtime.lastTargetZ)
                >= SilenceCreeperMath.TARGET_MOVE_REPATH_THRESHOLD_SQR;
        if (!targetMoved && !this.creeper.getNavigation().isDone()) {
            runtime.repathCooldown = SilenceCreeperMath.computeRepathInterval(distSqr);
            return;
        }

        runtime.lastTargetX = player.getX();
        runtime.lastTargetY = player.getY();
        runtime.lastTargetZ = player.getZ();
        runtime.hasLastTargetPos = true;

        boolean pathFound = this.creeper.getNavigation().moveTo(player, SilenceCreeperMath.CHASE_SPEED_MODIFIER);
        if (pathFound) {
            runtime.failedRepathBackoff = 0;
            runtime.repathCooldown = SilenceCreeperMath.computeRepathInterval(distSqr);
        } else {
            runtime.failedRepathBackoff = SilenceCreeperMath.nextFailedRepathBackoff(runtime.failedRepathBackoff);
            runtime.repathCooldown = runtime.failedRepathBackoff;
        }
    }
}
