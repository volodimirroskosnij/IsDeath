package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Dual-mode movement AI for Guardian Cows:
 * <ul>
 *   <li>When a Sacred Cow is detected (within 96 blocks): runs to surround and escort her continuously
 *       in a dynamic ring formation using zero-allocation slot math.</li>
 *   <li>When no Sacred Cow is nearby: periodically scans (every 20 ticks) for nearby unconverted plain
 *       adult Cows to recruit, otherwise roams long distances searching for a Sacred Cow.</li>
 * </ul>
 */
public final class GuardianSearchAndEscortGoal extends Goal {

    private static final double ESCORT_CLOSE_SPEED = 1.05;
    private static final double ESCORT_CATCHUP_SPEED = 1.30;
    private static final double ESCORT_CATCHUP_DIST_SQR = 42.25;
    private static final double ESCORT_SLOT_TOLERANCE_SQR = 2.25;
    private static final double PILGRIMAGE_WALK_SPEED = 1.05;
    private static final int REPATH_INTERVAL_TICKS = 10;
    private static final int RECRUIT_SCAN_INTERVAL_TICKS = 20;
    private static final int RECRUIT_EMPTY_BACKOFF_MAX_TICKS = 60;
    private static final int SEARCH_WANDER_COOLDOWN_TICKS = 50;

    private final Cow cow;
    @Nullable
    private Cow cachedRecruit;
    private int repathCooldown;
    private int recruitScanCooldown;
    private int currentRecruitInterval = RECRUIT_SCAN_INTERVAL_TICKS;
    private int wanderCooldown;

    public GuardianSearchAndEscortGoal(Cow cow) {
        this.cow = cow;
        this.recruitScanCooldown = Math.floorMod(cow.getId(), RECRUIT_SCAN_INTERVAL_TICKS);
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return cow.isAlive() && SektantCowModule.isGuardianCow(cow);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void stop() {
        this.cachedRecruit = null;
        SektantCowController.setGuardianCharging(cow, false);
    }

    @Override
    public void tick() {
        if (!(cow.level() instanceof ServerLevel level)) {
            return;
        }
        if (repathCooldown > 0) {
            repathCooldown--;
        }
        if (wanderCooldown > 0) {
            wanderCooldown--;
        }

        Cow sacred = SektantCowController.resolveCachedSacredCow(level, cow, SektantCowMath.GUARDIAN_SEARCH_RADIUS);
        if (sacred != null) {
            this.cachedRecruit = null;
            tickEscortSacredCow(level, sacred);
            return;
        }

        SektantCowController.setGuardianCharging(cow, false);

        // Peaceful pilgrimage: recruit nearby plain adult cows (throttled scan!) or roam searching for a Sacred Cow
        Cow recruit = resolveRecruitTarget(level);
        if (recruit != null) {
            if (repathCooldown <= 0) {
                repathCooldown = REPATH_INTERVAL_TICKS;
                cow.getNavigation().moveTo(recruit, PILGRIMAGE_WALK_SPEED);
            }
            return;
        }

        if (cow.getNavigation().isDone() && wanderCooldown <= 0) {
            Vec3 dest = DefaultRandomPos.getPos(cow, 20, 7);
            if (dest != null) {
                cow.getNavigation().moveTo(dest.x, dest.y, dest.z, PILGRIMAGE_WALK_SPEED);
                wanderCooldown = SEARCH_WANDER_COOLDOWN_TICKS + cow.getRandom().nextInt(35);
            } else {
                wanderCooldown = 20;
            }
        }
    }

    private void tickEscortSacredCow(ServerLevel level, Cow sacred) {
        double distToSacredSqr = cow.distanceToSqr(sacred);
        boolean farBehind = distToSacredSqr > ESCORT_CATCHUP_DIST_SQR;
        SektantCowController.setGuardianCharging(cow, farBehind);

        if (repathCooldown > 0 && !cow.getNavigation().isDone()) {
            return;
        }

        long now = level.getGameTime();
        double targetX = sacred.getX() + SektantCowMath.computeEscortRingOffsetX(cow.getId(), now);
        double targetY = sacred.getY();
        double targetZ = sacred.getZ() + SektantCowMath.computeEscortRingOffsetZ(cow.getId(), now);

        double dx = targetX - cow.getX();
        double dz = targetZ - cow.getZ();
        if (dx * dx + dz * dz <= ESCORT_SLOT_TOLERANCE_SQR && !farBehind) {
            repathCooldown = REPATH_INTERVAL_TICKS;
            cow.getLookControl().setLookAt(sacred, 20.0f, 20.0f);
            return;
        }

        repathCooldown = REPATH_INTERVAL_TICKS;
        double speed = farBehind ? ESCORT_CATCHUP_SPEED : ESCORT_CLOSE_SPEED;
        if (!cow.getNavigation().moveTo(targetX, targetY, targetZ, speed)) {
            cow.getNavigation().moveTo(sacred, speed);
        }
    }

    @Nullable
    private Cow resolveRecruitTarget(ServerLevel level) {
        if (this.cachedRecruit != null) {
            if (!SektantCowController.isConvertiblePlainCow(this.cachedRecruit)
                    || cow.distanceToSqr(this.cachedRecruit) > SektantCowMath.GUARDIAN_CONVERSION_SEEK_RADIUS_SQR) {
                this.cachedRecruit = null;
            } else {
                return this.cachedRecruit;
            }
        }
        if (recruitScanCooldown > 0) {
            recruitScanCooldown--;
            return null;
        }
        this.cachedRecruit = findNearestPlainCow(level);
        if (this.cachedRecruit != null) {
            this.currentRecruitInterval = RECRUIT_SCAN_INTERVAL_TICKS;
        } else {
            this.currentRecruitInterval = Math.min(RECRUIT_EMPTY_BACKOFF_MAX_TICKS, this.currentRecruitInterval + 20);
        }
        recruitScanCooldown = this.currentRecruitInterval;
        return this.cachedRecruit;
    }

    @Nullable
    private Cow findNearestPlainCow(ServerLevel level) {
        AABB box = cow.getBoundingBox().inflate(SektantCowMath.GUARDIAN_CONVERSION_SEEK_RADIUS);
        List<Cow> candidates = level.getEntitiesOfClass(Cow.class, box, SektantCowController::isConvertiblePlainCow);
        Cow best = null;
        double bestDistSqr = SektantCowMath.GUARDIAN_CONVERSION_SEEK_RADIUS_SQR;
        for (Cow other : candidates) {
            double distSqr = cow.distanceToSqr(other);
            if (distSqr < bestDistSqr) {
                bestDistSqr = distSqr;
                best = other;
            }
        }
        return best;
    }
}
