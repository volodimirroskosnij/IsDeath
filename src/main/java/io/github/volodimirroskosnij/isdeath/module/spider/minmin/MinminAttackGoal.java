package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.phys.Vec3;

/**
 * Fast pursuit (direct {@code MoveControl} steering on clear dry ground with staggered A* wall-climbing
 * fallback), fluid-safe pounce leap, and true bounding-box-gap zero-damage poison bite goal
 * for {@link MinminSpiderModule}.
 */
final class MinminAttackGoal extends Goal {

    private static final int REPATH_INTERVAL_TICKS = 12;
    private static final int POUNCE_COOLDOWN_TICKS = 26;
    private static final double DIRECT_STEER_MAX_DIST_SQR = 25.0;

    private final CaveSpider spider;
    private int repathCooldown;
    private boolean directSteerVerifiedSafe;
    private int fluidCheckCooldown;

    MinminAttackGoal(CaveSpider spider) {
        this.spider = spider;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = this.spider.getTarget();
        if (!MinminSpiderController.isValidEnemy(this.spider, target)
                || !MinminSpiderMath.isWithinAggroRange(this.spider.distanceToSqr(target))) {
            return false;
        }
        if (this.spider.level() instanceof ServerLevel level) {
            MinminRuntimeState runtime = MinminSpiderController.getOrCreateState(this.spider);
            BlockPos nest = MinminHordeManager.getBoundNest(level, runtime, level.getGameTime());
            if (nest != null && !MinminSpiderMath.isWithinNestTether(
                    this.spider.getX(), this.spider.getY(), this.spider.getZ(),
                    nest.getX(), nest.getY(), nest.getZ())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        this.repathCooldown = 0;
        this.fluidCheckCooldown = 0;
        this.directSteerVerifiedSafe = false;
        MinminSpiderController.getOrCreateState(this.spider).calmNestCrawling = false;
    }

    @Override
    public void stop() {
        this.spider.getNavigation().stop();
        this.directSteerVerifiedSafe = false;
        MinminSpiderController.getOrCreateState(this.spider).clearDesiredMove();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = this.spider.getTarget();
        if (target == null) {
            return;
        }
        this.spider.getLookControl().setLookAt(target, 45.0f, 45.0f);

        double dx = target.getX() - this.spider.getX();
        double dz = target.getZ() - this.spider.getZ();
        double horizDistSqr = dx * dx + dz * dz;
        double verticalGap = MinminSpiderMath.computeVerticalGap(
                this.spider.getY(),
                this.spider.getY() + this.spider.getBbHeight(),
                target.getY(),
                target.getY() + target.getBbHeight()
        );
        double reachSqr = MinminSpiderMath.computeBiteReachSqr(this.spider.getBbWidth(), target.getBbWidth());

        MinminRuntimeState runtime = MinminSpiderController.getOrCreateState(this.spider);
        runtime.setDesiredMove(target.getX(), target.getY() + target.getBbHeight() * 0.25, target.getZ());
        long now = this.spider.tickCount;

        // Pounce leap toward enemy if on ground at medium close range and path ahead is dry
        if (this.spider.onGround()
                && now >= runtime.nextPounceTick
                && horizDistSqr >= MinminSpiderMath.POUNCE_MIN_DIST_SQR
                && horizDistSqr <= MinminSpiderMath.POUNCE_MAX_DIST_SQR
                && verticalGap <= 2.0
                && this.spider.getRandom().nextInt(5) == 0) {
            double len = Math.sqrt(horizDistSqr);
            if (len > 1.0e-4) {
                double nx = dx / len;
                double nz = dz / len;
                int landX = Mth.floor(this.spider.getX() + nx * 1.4);
                int landY = Mth.floor(this.spider.getY());
                int landZ = Mth.floor(this.spider.getZ() + nz * 1.4);
                if (!MinminSpiderController.isFluidHazardous(
                        this.spider.level(), landX, landY, landZ, runtime.scratchPos)) {
                    Vec3 cur = this.spider.getDeltaMovement();
                    this.spider.setDeltaMovement(
                            nx * MinminSpiderMath.POUNCE_HORIZONTAL_IMPULSE + cur.x * 0.2,
                            MinminSpiderMath.POUNCE_VERTICAL_VELOCITY,
                            nz * MinminSpiderMath.POUNCE_HORIZONTAL_IMPULSE + cur.z * 0.2
                    );
                    runtime.nextPounceTick = now + POUNCE_COOLDOWN_TICKS;
                }
            }
        }

        // Fast-path direct steering on dry unobstructed ground (avoids 30 concurrent A* pathing runs!)
        boolean canDirectCandidate = horizDistSqr <= DIRECT_STEER_MAX_DIST_SQR
                && Math.abs(target.getY() - this.spider.getY()) <= 1.2
                && !this.spider.horizontalCollision
                && !this.spider.isClimbing();
        if (canDirectCandidate) {
            if (--this.fluidCheckCooldown <= 0) {
                this.fluidCheckCooldown = 5;
                this.directSteerVerifiedSafe = this.spider.getSensing().hasLineOfSight(target)
                        && MinminSpiderController.isDirectStepSafeFromFluid(
                        this.spider.level(), this.spider, runtime.scratchPos, target.getX(), target.getZ());
            }
        } else {
            this.directSteerVerifiedSafe = false;
            this.fluidCheckCooldown = 0;
        }

        if (this.directSteerVerifiedSafe) {
            if (!this.spider.getNavigation().isDone()) {
                this.spider.getNavigation().stop();
            }
            this.spider.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), 1.0);
        } else {
            if (--this.repathCooldown <= 0) {
                this.repathCooldown = REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
                if (!MinminSpiderController.isFluidHazardous(
                        this.spider.level(), target.getBlockX(), target.getBlockY(), target.getBlockZ(),
                        runtime.scratchPos)) {
                    this.spider.getNavigation().moveTo(target, 1.0);
                }
            }
            // Vanilla PathNavigation stops ~0.75 blocks from the target node; nudge right up against
            // the target hitbox when very close on dry ground so point-blank bites always connect.
            if (horizDistSqr <= 2.25
                    && horizDistSqr > reachSqr
                    && verticalGap <= 0.35
                    && this.spider.getNavigation().isDone()
                    && MinminSpiderController.isDirectStepSafeFromFluid(
                    this.spider.level(), this.spider, runtime.scratchPos, target.getX(), target.getZ())) {
                this.spider.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), 1.0);
            }
        }

        if (horizDistSqr <= reachSqr
                && verticalGap <= MinminSpiderMath.MAX_VERTICAL_BITE_GAP
                && now >= runtime.nextBiteTick) {
            this.spider.doHurtTarget(target);
        }
    }
}
