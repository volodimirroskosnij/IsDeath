package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.world.entity.monster.Zombie;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps pursuit active through walls and guides the Mole onto and up climbable ladders.
 */
public final class MoleAttackGoal extends ZombieAttackGoal {

    private static final int LADDER_GUIDE_TTL_TICKS = 24;
    private static final int LADDER_STUCK_ABORT_TICKS = 4;
    private static final double DIRECT_STEP_IN_DIST_SQR = 2.25;

    private int moleTicksUntilNextAttack;
    @Nullable
    private BlockPos guidedLadder;
    private int ladderGuideTicksRemaining;
    private int ladderStuckTicks;
    @Nullable
    private Direction lastClimbStepDirection;
    private int topOutAssistTicks;

    public MoleAttackGoal(Zombie zombie, double speedModifier) {
        super(zombie, speedModifier, true);
    }

    @Override
    public boolean canUse() {
        LivingEntity target = this.mob.getTarget();
        if (target != null
                && target.isAlive()
                && this.mob.canAttack(target)
                && MoleMiningController.shouldDeferVanillaAttackPath(this.mob, target)) {
            return true;
        }
        if (super.canUse()) {
            return true;
        }
        return target != null && target.isAlive() && this.mob.canAttack(target);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = this.mob.getTarget();
        return target != null && target.isAlive() && super.canContinueToUse();
    }

    @Override
    public void start() {
        super.start();
        this.moleTicksUntilNextAttack = 0;
    }

    @Override
    public void stop() {
        super.stop();
        this.moleTicksUntilNextAttack = 0;
        this.guidedLadder = null;
        this.ladderGuideTicksRemaining = 0;
        this.ladderStuckTicks = 0;
        this.lastClimbStepDirection = null;
        this.topOutAssistTicks = 0;
    }

    @Override
    public void tick() {
        LivingEntity target = this.mob.getTarget();
        if (target == null) {
            return;
        }
        this.moleTicksUntilNextAttack = Math.max(this.moleTicksUntilNextAttack - 1, 0);

        if (this.mob.onClimbable()) {
            this.guidedLadder = null;
            this.ladderGuideTicksRemaining = 0;
            MoleMiningController.getOrCreateState(this.mob).ladderAssistUntilTick = this.mob.tickCount + 4L;
            Direction stepDir = MoleLadderHelper.tickActiveClimb(this.mob, target);
            if (stepDir != null) {
                this.lastClimbStepDirection = stepDir;
                this.topOutAssistTicks = 4;
            }
            this.mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
            this.resetAttackCooldownIfNeededAndAttack(target);
            return;
        }

        if (this.topOutAssistTicks > 0 && this.lastClimbStepDirection != null) {
            this.topOutAssistTicks--;
            MoleMiningController.getOrCreateState(this.mob).ladderAssistUntilTick = this.mob.tickCount + 4L;
            MoleLadderHelper.finishTopOut(this.mob, this.lastClimbStepDirection, target);
            this.mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
            return;
        }
        this.lastClimbStepDirection = null;

        if (MoleLadderHelper.shouldClimbUp(this.mob.getY(), target.getY())) {
            updateLadderGuidance(target);
            if (this.guidedLadder != null) {
                MoleMiningController.getOrCreateState(this.mob).ladderAssistUntilTick = this.mob.tickCount + 4L;
                guideOntoLadder(this.guidedLadder);
                this.mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
                this.resetAttackCooldownIfNeededAndAttack(target);
                return;
            }
        } else {
            this.guidedLadder = null;
            this.ladderGuideTicksRemaining = 0;
            this.ladderStuckTicks = 0;
        }

        if (MoleMiningController.shouldDeferVanillaAttackPath(this.mob, target)) {
            this.mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
            this.resetAttackCooldownIfNeededAndAttack(target);
            return;
        }

        super.tick();
    }

    @Override
    protected void resetAttackCooldown() {
        this.moleTicksUntilNextAttack = this.adjustedTickDelay(20);
        super.resetAttackCooldown();
    }

    @Override
    protected boolean isTimeToAttack() {
        return this.moleTicksUntilNextAttack <= 0;
    }

    @Override
    protected int getTicksUntilNextAttack() {
        return this.moleTicksUntilNextAttack;
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity enemy, double distToEnemySqr) {
        double reachSqr = this.getAttackReachSqr(enemy);
        if (distToEnemySqr <= reachSqr && this.moleTicksUntilNextAttack <= 0) {
            this.resetAttackCooldown();
            this.mob.swing(InteractionHand.MAIN_HAND);
            this.mob.doHurtTarget(enemy);
        }
    }

    private void resetAttackCooldownIfNeededAndAttack(LivingEntity target) {
        double distSqr = this.mob.getPerceivedTargetDistanceSquareForMeleeAttack(target);
        this.checkAndPerformAttack(target, distSqr);
    }

    private void updateLadderGuidance(LivingEntity target) {
        if (this.guidedLadder != null) {
            if (--this.ladderGuideTicksRemaining <= 0
                    || !this.mob.level().getBlockState(this.guidedLadder).is(BlockTags.CLIMBABLE)) {
                this.guidedLadder = null;
                this.ladderStuckTicks = 0;
            } else if (this.mob.horizontalCollision && ++this.ladderStuckTicks >= LADDER_STUCK_ABORT_TICKS) {
                this.guidedLadder = null;
                this.ladderGuideTicksRemaining = 0;
                this.ladderStuckTicks = 0;
                MoleMiningController.getOrCreateState(this.mob).ladderAssistUntilTick = -1L;
            } else {
                if (!this.mob.horizontalCollision) {
                    this.ladderStuckTicks = 0;
                }
                return;
            }
        }

        if (Math.floorMod(this.mob.tickCount + this.mob.getId(), MoleLadderHelper.LADDER_SCAN_INTERVAL_TICKS) == 0
                && MoleLadderHelper.isLocallyBlockedBelowTarget(this.mob, target)) {
            BlockPos ladder = MoleLadderHelper.findNearbyUpwardLadder(this.mob, target);
            if (ladder != null) {
                this.guidedLadder = ladder;
                this.ladderGuideTicksRemaining = LADDER_GUIDE_TTL_TICKS;
                this.ladderStuckTicks = 0;
            }
        }
    }

    private void guideOntoLadder(BlockPos ladderPos) {
        double lx = ladderPos.getX() + 0.5;
        double ly = ladderPos.getY();
        double lz = ladderPos.getZ() + 0.5;
        double distSqr = this.mob.distanceToSqr(lx, ly, lz);
        if (distSqr <= DIRECT_STEP_IN_DIST_SQR) {
            this.mob.getMoveControl().setWantedPosition(lx, ly + 0.5, lz, 1.0);
        } else if (!ladderPos.equals(this.mob.getNavigation().getTargetPos())
                || this.mob.getNavigation().isDone()
                || Math.floorMod(this.mob.tickCount, 6) == 0) {
            this.mob.getNavigation().moveTo(lx, ly, lz, 1.0);
        }
    }
}
