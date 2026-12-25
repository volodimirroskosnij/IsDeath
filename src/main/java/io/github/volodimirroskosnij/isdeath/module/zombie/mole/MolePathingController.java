package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Owns jumpless A* path probing, exponential probe backoff, wall-scan caching,
 * movement-progress tracking, and dead-end detection for {@link MoleMiningController}.
 */
final class MolePathingController {

    static final double JUMPLESS_PATH_PROBE_MAX_DIST = 40.0;
    static final double JUMPLESS_PATH_PROBE_MAX_DIST_SQR =
            JUMPLESS_PATH_PROBE_MAX_DIST * JUMPLESS_PATH_PROBE_MAX_DIST;
    static final int WALL_SCAN_CACHE_TTL_TICKS = 8;
    static final long REPROBE_AFTER_BREAK_TICKS = 8L;

    private static final int[] FAILED_PATH_PROBE_BACKOFF_TICKS = {12, 24, 40};
    private static final int DEAD_END_STUCK_TICKS = 20;
    private static final double PROGRESS_MOVEMENT_THRESHOLD_SQR = 0.04;

    private MolePathingController() {
    }

    static boolean shouldDeferVanillaAttackPath(Mob mob, LivingEntity target) {
        if (target.distanceToSqr(mob) > JUMPLESS_PATH_PROBE_MAX_DIST_SQR) {
            return true;
        }
        if (mob instanceof IsDeathMobData data && data.isdeath$getRuntimeData() instanceof MoleRuntimeState runtime) {
            if (runtime.activelyTunneling
                    || runtime.wallSeekDir != null
                    || runtime.holdingPosition
                    || runtime.activeBreakPos != null) {
                return true;
            }
            if (runtime.nextPathProbeTick > mob.tickCount && mob.getNavigation().getPath() == null) {
                return true;
            }
        }
        if (target.getY() - mob.getY() >= MoleMiningController.CARVED_ASCENT_MIN_DELTA_Y || mob.horizontalCollision) {
            return true;
        }
        Path current = mob.getNavigation().getPath();
        if (current == null && !mob.getSensing().hasLineOfSight(target)) {
            return true;
        }
        if (mob.level() instanceof ServerLevel level) {
            return current != null && !MoleNavigationHelper.isJumplessPathValid(level, mob, current, target.position());
        }
        return false;
    }

    static int computePathProbeBackoffTicks(int failedAttempts) {
        int index = Math.min(FAILED_PATH_PROBE_BACKOFF_TICKS.length - 1, Math.max(0, failedAttempts - 1));
        return FAILED_PATH_PROBE_BACKOFF_TICKS[index];
    }

    static long computePathProbeTickAfterBreak(long currentNextProbeTick, long tickCount) {
        if (currentNextProbeTick > tickCount + REPROBE_AFTER_BREAK_TICKS) {
            return tickCount + REPROBE_AFTER_BREAK_TICKS;
        }
        return currentNextProbeTick <= tickCount ? -1L : currentNextProbeTick;
    }

    static void invalidateWallScanCaches(MoleRuntimeState runtime) {
        runtime.cachedWallDistUntilTick = -1L;
        runtime.cachedNearbyWallUntilTick = -1L;
    }

    static int getCachedDirectWallDistance(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            BlockPos mobPos,
            Direction dir,
            int range
    ) {
        if (runtime.cachedWallDistUntilTick >= mob.tickCount
                && runtime.cachedWallDistDir == dir
                && runtime.cachedWallDistRange == range
                && mobPos.equals(runtime.cachedWallDistPos)) {
            return runtime.cachedWallDist;
        }
        int dist = MoleNavigationHelper.findWallDistance(level, mobPos, dir, range);
        runtime.cachedWallDistPos = mobPos.immutable();
        runtime.cachedWallDistDir = dir;
        runtime.cachedWallDistRange = range;
        runtime.cachedWallDist = dist;
        runtime.cachedWallDistUntilTick = mob.tickCount + WALL_SCAN_CACHE_TTL_TICKS;
        return dist;
    }

    @Nullable
    static Direction getCachedNearbyUpwardCarveWall(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            BlockPos mobPos,
            Vec3 destVec,
            int range
    ) {
        if (runtime.cachedNearbyWallUntilTick >= mob.tickCount
                && runtime.cachedNearbyWallRange == range
                && mobPos.equals(runtime.cachedNearbyWallPos)) {
            return runtime.cachedNearbyWallDir;
        }
        Direction dir = MoleNavigationHelper.findNearbyUpwardCarveWall(level, mobPos, destVec, range);
        runtime.cachedNearbyWallPos = mobPos.immutable();
        runtime.cachedNearbyWallRange = range;
        runtime.cachedNearbyWallDir = dir;
        runtime.cachedNearbyWallUntilTick = mob.tickCount + WALL_SCAN_CACHE_TTL_TICKS;
        return dir;
    }

    static boolean resolveOrProbeJumplessPath(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            LivingEntity target,
            Vec3 destVec,
            boolean requireGentleForward,
            boolean allowFreshProbe,
            @Nullable boolean[] probedThisTick
    ) {
        if (mob.horizontalCollision) {
            return false;
        }
        Path current = mob.getNavigation().getPath();
        if (MoleNavigationHelper.isJumplessPathValid(level, mob, current, destVec)
                && (!requireGentleForward || MoleNavigationHelper.isForwardGentlePath(mob, current, destVec))) {
            runtime.consecutiveFailedPathProbes = 0;
            return true;
        }
        if (!allowFreshProbe
                || mob.distanceToSqr(destVec.x, destVec.y, destVec.z) > JUMPLESS_PATH_PROBE_MAX_DIST_SQR) {
            return false;
        }
        if (runtime.nextPathProbeTick < 0L) {
            if (Math.floorMod(mob.tickCount + mob.getId(), 8) != 0) {
                return false;
            }
        } else if (mob.tickCount < runtime.nextPathProbeTick) {
            return false;
        }
        if (probedThisTick != null) {
            probedThisTick[0] = true;
        }
        Path probed = mob.getNavigation().createPath(target, 0);
        if (MoleNavigationHelper.isJumplessPathValid(level, mob, probed, destVec)
                && (!requireGentleForward || MoleNavigationHelper.isForwardGentlePath(mob, probed, destVec))) {
            runtime.consecutiveFailedPathProbes = 0;
            runtime.nextPathProbeTick = mob.tickCount + 8L;
            mob.getNavigation().moveTo(probed, 1.0);
            return true;
        }
        runtime.consecutiveFailedPathProbes++;
        runtime.nextPathProbeTick = mob.tickCount + computePathProbeBackoffTicks(runtime.consecutiveFailedPathProbes);
        return false;
    }

    static boolean isDeadEnded(ServerLevel level, Mob mob, MoleRuntimeState runtime, Vec3 destVec) {
        Path path = mob.getNavigation().getPath();
        if (!mob.horizontalCollision && MoleNavigationHelper.isJumplessPathValid(level, mob, path, destVec)) {
            return false;
        }
        return mob.tickCount - runtime.lastProgressTick >= DEAD_END_STUCK_TICKS;
    }

    static void updateProgressTracker(Mob mob, MoleRuntimeState runtime) {
        if (!runtime.progressInitialized) {
            runtime.progressInitialized = true;
            runtime.lastProgressTick = mob.tickCount;
            runtime.lastProgressX = mob.getX();
            runtime.lastProgressY = mob.getY();
            runtime.lastProgressZ = mob.getZ();
            return;
        }
        double dx = mob.getX() - runtime.lastProgressX;
        double dy = mob.getY() - runtime.lastProgressY;
        double dz = mob.getZ() - runtime.lastProgressZ;
        if (dx * dx + dy * dy + dz * dz >= PROGRESS_MOVEMENT_THRESHOLD_SQR) {
            runtime.lastProgressTick = mob.tickCount;
            runtime.lastProgressX = mob.getX();
            runtime.lastProgressY = mob.getY();
            runtime.lastProgressZ = mob.getZ();
        }
    }

    static Direction resolveWanderDirection(Mob mob) {
        if (mob.getMoveControl().hasWanted()) {
            double dx = mob.getMoveControl().getWantedX() - mob.getX();
            double dz = mob.getMoveControl().getWantedZ() - mob.getZ();
            if (dx * dx + dz * dz > 0.01) {
                return MoleNavigationHelper.chooseCardinalWithHysteresis(dx, dz, null);
            }
        }
        Vec3 look = mob.getLookAngle();
        return MoleNavigationHelper.chooseCardinalWithHysteresis(look.x, look.z, null);
    }
}
