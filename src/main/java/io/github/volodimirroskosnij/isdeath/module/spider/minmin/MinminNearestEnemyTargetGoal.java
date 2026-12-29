package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.CaveSpider;
import org.jetbrains.annotations.Nullable;

/**
 * Always-aggressive (24/7) crowd-balanced nearest-enemy acquisition goal for {@link MinminSpiderModule}
 * within {@value MinminSpiderMath#AGGRO_RADIUS} blocks: reads the horde's shared 10-tick enemy
 * snapshot and spreads the swarm across all nearby enemies so each spider attacks its own nearest
 * under-saturated foe instead of all 30 piling onto one single target, strictly excluding all {@code minmin}.
 */
final class MinminNearestEnemyTargetGoal extends Goal {

    private static final int SCAN_INTERVAL_TICKS = 8;
    private static final double RETARGET_HYSTERESIS = 1.5;

    private final CaveSpider spider;
    @Nullable
    private LivingEntity pendingTarget;

    MinminNearestEnemyTargetGoal(CaveSpider spider) {
        this.spider = spider;
        this.setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (!(this.spider.level() instanceof ServerLevel level)) {
            return false;
        }
        MinminRuntimeState runtime = MinminSpiderController.getOrCreateState(this.spider);
        long now = this.spider.tickCount;
        if (runtime.nextTargetScanTick >= 0L && now < runtime.nextTargetScanTick) {
            return false;
        }
        runtime.nextTargetScanTick = now + SCAN_INTERVAL_TICKS + (this.spider.getId() & 3);
        LivingEntity best = findBestSpreadEnemy(level, runtime, null);
        if (best == null) {
            return false;
        }
        this.pendingTarget = best;
        return true;
    }

    @Override
    public void start() {
        this.spider.setTarget(this.pendingTarget);
        this.pendingTarget = null;
    }

    @Override
    public boolean canContinueToUse() {
        if (!(this.spider.level() instanceof ServerLevel level)) {
            return false;
        }
        MinminRuntimeState runtime = MinminSpiderController.getOrCreateState(this.spider);
        LivingEntity current = this.spider.getTarget();
        if (!MinminSpiderController.isValidEnemy(this.spider, current)
                || !MinminSpiderMath.isWithinAggroRange(this.spider.distanceToSqr(current))) {
            LivingEntity replacement = findBestSpreadEnemy(level, runtime, null);
            if (replacement != null) {
                this.spider.setTarget(replacement);
                return true;
            }
            this.spider.setTarget(null);
            return false;
        }

        // Periodically rebalance onto a much closer or less crowded enemy with hysteresis to avoid thrashing
        long now = this.spider.tickCount;
        if (now >= runtime.nextTargetScanTick) {
            runtime.nextTargetScanTick = now + SCAN_INTERVAL_TICKS + (this.spider.getId() & 3);
            LivingEntity better = findBestSpreadEnemy(level, runtime, current);
            if (better != null && better != current) {
                this.spider.setTarget(better);
            }
        }
        return true;
    }

    @Override
    public void stop() {
        this.spider.setTarget(null);
        this.pendingTarget = null;
    }

    @Nullable
    private LivingEntity findBestSpreadEnemy(
            ServerLevel level,
            MinminRuntimeState runtime,
            @Nullable LivingEntity currentTarget
    ) {
        long gameTime = level.getGameTime();
        List<LivingEntity> candidates = MinminHordeManager.getOrRefreshSharedEnemies(
                level, this.spider, runtime, gameTime);
        if (candidates.isEmpty()) {
            return null;
        }

        // Fast path when only 1 valid enemy is in range (avoids sqrt and horde-attacker loop)
        int validInRange = 0;
        LivingEntity soleValid = null;
        for (int i = 0; i < candidates.size(); i++) {
            LivingEntity candidate = candidates.get(i);
            if (MinminSpiderController.isValidEnemy(this.spider, candidate)
                    && this.spider.distanceToSqr(candidate) <= MinminSpiderMath.AGGRO_RADIUS_SQR) {
                validInRange++;
                soleValid = candidate;
            }
        }
        if (validInRange == 0) {
            return null;
        }
        if (validInRange == 1) {
            return soleValid;
        }

        MinminHordeManager.HordeRecord horde = MinminHordeManager.getAndRefreshHorde(level, runtime, gameTime);
        int hordeSize = horde != null ? Math.max(1, horde.members.size()) : 1;
        int idealPerTarget = Math.max(1, hordeSize / validInRange);

        LivingEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        double currentScore = Double.POSITIVE_INFINITY;

        for (int i = 0; i < candidates.size(); i++) {
            LivingEntity candidate = candidates.get(i);
            if (!MinminSpiderController.isValidEnemy(this.spider, candidate)) {
                continue;
            }
            double distSqr = this.spider.distanceToSqr(candidate);
            if (distSqr > MinminSpiderMath.AGGRO_RADIUS_SQR) {
                continue;
            }
            double dist = Math.sqrt(distSqr);
            int others = validInRange > 1
                    ? MinminHordeManager.countOtherHordeAttackers(horde, this.spider, candidate)
                    : 0;
            double score = MinminSpiderMath.computeSpreadTargetScore(dist, others, idealPerTarget);
            if (candidate == currentTarget) {
                currentScore = score;
            }
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }

        if (currentTarget != null && best != currentTarget && bestScore + RETARGET_HYSTERESIS >= currentScore) {
            return currentTarget;
        }
        return best;
    }
}
