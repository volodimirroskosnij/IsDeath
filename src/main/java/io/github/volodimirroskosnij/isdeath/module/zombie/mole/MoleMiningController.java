package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * High-level mining and jump-restricted pursuit coordinator for {@link MoleModule}.
 * Delegates block-break execution to {@link MoleBreakExecutor}, tunnel block selection/steering
 * to {@link MoleTunnelPlanner}, idle ore hunting to {@link MoleOreController}, and jumpless A*
 * probing / wall caches to {@link MolePathingController}.
 */
public final class MoleMiningController {

    public static final String NBT_BLOCKS_BROKEN = MoleBreakExecutor.NBT_BLOCKS_BROKEN;
    public static final String NBT_ALIVE_TICKS = MoleBreakExecutor.NBT_ALIVE_TICKS;

    public static final double BASE_IRON_PICKAXE_SPEED = MoleBreakExecutor.BASE_IRON_PICKAXE_SPEED;
    public static final double BLOCK_BONUS_PER_BREAK = MoleBreakExecutor.BLOCK_BONUS_PER_BREAK;
    public static final double TIME_BONUS_PER_MINUTE = MoleBreakExecutor.TIME_BONUS_PER_MINUTE;
    public static final int TICKS_PER_MINUTE = MoleBreakExecutor.TICKS_PER_MINUTE;
    public static final double MAX_SPEED_MULTIPLIER = MoleBreakExecutor.MAX_SPEED_MULTIPLIER;
    public static final int MIN_BREAK_TICKS = MoleBreakExecutor.MIN_BREAK_TICKS;
    public static final float MAX_PROGRESS_PER_TICK = MoleBreakExecutor.MAX_PROGRESS_PER_TICK;
    public static final double JUMPLESS_PATH_PROBE_MAX_DIST = MolePathingController.JUMPLESS_PATH_PROBE_MAX_DIST;
    public static final double JUMPLESS_PATH_PROBE_MAX_DIST_SQR = MolePathingController.JUMPLESS_PATH_PROBE_MAX_DIST_SQR;
    public static final int WALL_SCAN_CACHE_TTL_TICKS = MolePathingController.WALL_SCAN_CACHE_TTL_TICKS;
    public static final long REPROBE_AFTER_BREAK_TICKS = MolePathingController.REPROBE_AFTER_BREAK_TICKS;

    static final double MAX_BREAK_REACH_SQR = MoleTunnelPlanner.MAX_BREAK_REACH_SQR;
    static final double CARVED_ASCENT_MIN_DELTA_Y = MoleTunnelPlanner.CARVED_ASCENT_MIN_DELTA_Y;

    private static final int WANDER_OBSTRUCT_WINDOW_TICKS = 25;

    private MoleMiningController() {
    }

    static BlockPos resolveFootPos(Mob mob) {
        return MoleTunnelPlanner.resolveFootPos(mob);
    }

    static MoleRuntimeState getOrCreateState(Mob mob) {
        if (mob instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof MoleRuntimeState existing) {
                return existing;
            }
            MoleRuntimeState created = new MoleRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new MoleRuntimeState();
    }

    public static boolean isCarvedStepWalkUpAllowed(Mob mob) {
        if (mob instanceof IsDeathMobData data && data.isdeath$getRuntimeData() instanceof MoleRuntimeState runtime) {
            return mob.tickCount <= runtime.allowCarvedJumpUntilTick;
        }
        return false;
    }

    public static boolean isActivelyTunneling(Mob mob) {
        if (mob instanceof IsDeathMobData data && data.isdeath$getRuntimeData() instanceof MoleRuntimeState runtime) {
            return runtime.activelyTunneling;
        }
        return false;
    }

    public static boolean shouldDeferVanillaAttackPath(Mob mob, LivingEntity target) {
        return MolePathingController.shouldDeferVanillaAttackPath(mob, target);
    }

    public static int computePathProbeBackoffTicks(int failedAttempts) {
        return MolePathingController.computePathProbeBackoffTicks(failedAttempts);
    }

    public static long computePathProbeTickAfterBreak(long currentNextProbeTick, long tickCount) {
        return MolePathingController.computePathProbeTickAfterBreak(currentNextProbeTick, tickCount);
    }

    public static boolean isSuppressingWander(Mob mob) {
        if (mob instanceof IsDeathMobData data && data.isdeath$getRuntimeData() instanceof MoleRuntimeState runtime) {
            return MoleOreController.isTargetingOre(runtime) || runtime.holdingPosition;
        }
        return false;
    }

    public static double computeSpeedMultiplier(int blocksBroken, long aliveTicks) {
        return MoleBreakExecutor.computeSpeedMultiplier(blocksBroken, aliveTicks);
    }

    public static float computeDestroyProgressPerTick(float hardness, int blocksBroken, long aliveTicks) {
        return MoleBreakExecutor.computeDestroyProgressPerTick(hardness, blocksBroken, aliveTicks);
    }

    public static int computeCrackStage(float progress) {
        return MoleBreakExecutor.computeCrackStage(progress);
    }

    public static boolean isProtectedMovementBlock(BlockState state) {
        return MoleTunnelPlanner.isProtectedMovementBlock(state);
    }

    public static List<BlockPos> buildTargetTunnelCandidates(
            BlockPos mobPos,
            int stepX,
            int stepZ,
            double deltaY,
            double horizDistSqr,
            boolean upwardRockCarveMode,
            boolean allowDownhillStepFloor
    ) {
        return MoleTunnelPlanner.buildTargetTunnelCandidates(
                mobPos, stepX, stepZ, deltaY, horizDistSqr, upwardRockCarveMode, allowDownhillStepFloor);
    }

    public static List<BlockPos> buildTargetTunnelCandidates(
            BlockPos mobPos,
            int stepX,
            int stepZ,
            double deltaY,
            double horizDistSqr,
            boolean upwardRockCarveMode
    ) {
        return MoleTunnelPlanner.buildTargetTunnelCandidates(
                mobPos, stepX, stepZ, deltaY, horizDistSqr, upwardRockCarveMode, true);
    }

    public static boolean shouldKeepWallSeek(
            double deltaY,
            boolean hasWallOrCarveAhead,
            boolean hasRecentProgressOrBreak,
            boolean withinGraceWindow
    ) {
        return MoleTunnelPlanner.shouldKeepWallSeek(
                deltaY, hasWallOrCarveAhead, hasRecentProgressOrBreak, withinGraceWindow);
    }

    public static List<BlockPos> buildHorizontal1x2Candidates(BlockPos mobPos, int stepX, int stepZ) {
        return MoleTunnelPlanner.buildHorizontal1x2Candidates(mobPos, stepX, stepZ);
    }

    public static void flushStateToNbt(Mob mob, CompoundTag state) {
        MoleBreakExecutor.flushStateToNbt(mob, state);
    }

    public static void tick(Mob mob, CompoundTag state) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }

        MoleRuntimeState runtime = getOrCreateState(mob);
        try {
            tickInternal(level, mob, state, runtime);
        } finally {
            syncMiningVisualFlag(mob, runtime);
        }
    }

    private static void tickInternal(ServerLevel level, Mob mob, CompoundTag state, MoleRuntimeState runtime) {
        if (!runtime.aliveTicksInitialized) {
            runtime.aliveTicks = Math.max(0L, state.getLong(NBT_ALIVE_TICKS));
            runtime.aliveTicksInitialized = true;
        }
        if (!runtime.blocksBrokenInitialized) {
            runtime.blocksBroken = Math.max(0, state.getInt(NBT_BLOCKS_BROKEN));
            runtime.blocksBrokenInitialized = true;
        }
        long aliveTicks = ++runtime.aliveTicks;

        MolePathingController.updateProgressTracker(mob, runtime);
        runtime.activelyTunneling = false;
        runtime.holdingPosition = false;

        if (mob.isPassenger() || mob.onClimbable() || mob.tickCount <= runtime.ladderAssistUntilTick) {
            runtime.lockedTunnelDir = null;
            runtime.wallSeekDir = null;
            runtime.wallSeekUntilTick = -1L;
            runtime.miningVisualUntilTick = -1L;
            MoleBreakExecutor.clearActiveBreak(level, mob, runtime);
            return;
        }

        LivingEntity target = mob.getTarget();
        if (target != null) {
            if (target.getId() != runtime.lastTargetId) {
                runtime.lastTargetId = target.getId();
                runtime.nextPathProbeTick = -1L;
                runtime.consecutiveFailedPathProbes = 0;
            }
            MoleOreController.clearOreState(runtime);
            tickTargetedDestination(
                    level, mob, state, runtime, aliveTicks,
                    target.getX(), target.getY(), target.getZ(), target);
            return;
        }
        runtime.lastTargetId = -1;

        if (MoleOreController.tickIdleOreMining(level, mob, state, runtime, aliveTicks)) {
            return;
        }

        runtime.lockedTunnelDir = null;
        runtime.wallSeekDir = null;
        runtime.wallSeekUntilTick = -1L;
        tickWanderingMining(level, mob, state, runtime, aliveTicks);
    }

    public static void cleanup(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        if (data.isdeath$getRuntimeData() instanceof MoleRuntimeState runtime) {
            runtime.miningVisualUntilTick = -1L;
            MoleBreakExecutor.clearActiveBreak(level, mob, runtime);
        }
        clearMiningVisualFlag(data);
    }

    private static void syncMiningVisualFlag(Mob mob, MoleRuntimeState runtime) {
        if (!(mob instanceof IsDeathMobData data)) {
            return;
        }
        boolean mining = runtime.activeBreakPos != null || mob.tickCount <= runtime.miningVisualUntilTick;
        byte current = data.isdeath$getActionFlags();
        byte updated = mining
                ? (byte) (current | MoleModule.ACTION_FLAG_MINING)
                : (byte) (current & ~MoleModule.ACTION_FLAG_MINING);
        data.isdeath$setActionFlags(updated);
    }

    private static void clearMiningVisualFlag(IsDeathMobData data) {
        byte current = data.isdeath$getActionFlags();
        data.isdeath$setActionFlags((byte) (current & ~MoleModule.ACTION_FLAG_MINING));
    }

    static boolean tickTargetedDestination(
            ServerLevel level,
            Mob mob,
            CompoundTag state,
            MoleRuntimeState runtime,
            long aliveTicks,
            double destX,
            double destY,
            double destZ,
            @Nullable LivingEntity combatTarget
    ) {
        if (combatTarget != null
                && mob.isWithinMeleeAttackRange(combatTarget)
                && mob.getSensing().hasLineOfSight(combatTarget)) {
            runtime.miningVisualUntilTick = -1L;
            MoleBreakExecutor.clearActiveBreak(level, mob, runtime);
            runtime.lockedTunnelDir = null;
            runtime.wallSeekDir = null;
            runtime.wallSeekUntilTick = -1L;
            return false;
        }

        double dx = destX - mob.getX();
        double dz = destZ - mob.getZ();
        double deltaY = destY - mob.getY();
        double horizDistSqr = dx * dx + dz * dz;
        BlockPos mobPos = MoleTunnelPlanner.resolveFootPos(mob);
        Vec3 destVec = new Vec3(destX, destY, destZ);

        boolean targetOnIsolatedPillar = combatTarget != null
                && deltaY >= CARVED_ASCENT_MIN_DELTA_Y
                && MolePillarHelper.isTargetStandingOnIsolatedPillar(level, mobPos.getY(), combatTarget);

        int wallSeekRange = combatTarget == null ? 3 : MoleNavigationHelper.MAX_WALL_SEEK_RANGE;
        refreshWallSeekState(level, mob, runtime, mobPos, deltaY, targetOnIsolatedPillar, wallSeekRange);

        Direction primary = runtime.wallSeekDir != null
                ? runtime.wallSeekDir
                : MoleNavigationHelper.chooseCardinalWithHysteresis(dx, dz, runtime.lockedTunnelDir);
        runtime.lockedTunnelDir = primary;

        boolean isolatedPillarAhead = combatTarget != null
                && deltaY >= CARVED_ASCENT_MIN_DELTA_Y
                && (MolePillarHelper.isIsolated1x1PillarAhead(
                                level, mobPos.offset(primary.getStepX(), 1, primary.getStepZ()), combatTarget)
                        || MolePillarHelper.isIsolated1x1PillarAhead(
                                level, mobPos.offset(primary.getStepX(), 0, primary.getStepZ()), combatTarget));

        boolean upwardCarve = !isolatedPillarAhead
                && MoleTunnelPlanner.shouldUseUpwardRockCarve(level, mob, mobPos, primary, deltaY);

        boolean preferWalkFirst = combatTarget != null
                && runtime.wallSeekDir == null
                && !isolatedPillarAhead
                && deltaY < CARVED_ASCENT_MIN_DELTA_Y
                && !mob.horizontalCollision;
        boolean[] probedThisTick = new boolean[1];
        boolean hasJumplessPath = preferWalkFirst
                && MolePathingController.resolveOrProbeJumplessPath(
                        level, mob, runtime, combatTarget, destVec, true, true, probedThisTick);

        BlockPos targetBlock = hasJumplessPath
                ? null
                : MoleTunnelPlanner.findTargetBlockForPursuit(
                        level, mob, runtime, mobPos, primary, dx, dz, deltaY, horizDistSqr,
                        upwardCarve, isolatedPillarAhead, destVec);

        if (!hasJumplessPath && combatTarget != null && targetBlock == null && runtime.wallSeekDir == null) {
            hasJumplessPath = MolePathingController.resolveOrProbeJumplessPath(
                    level, mob, runtime, combatTarget, destVec, deltaY < 0.0, !probedThisTick[0], probedThisTick);
        }
        if (hasJumplessPath) {
            runtime.wallSeekDir = null;
            runtime.wallSeekUntilTick = -1L;
        }

        boolean readyCarvedClimbAhead = upwardCarve
                && MoleTunnelPlanner.isCarvedStepJumpReady(level, mob, mobPos, primary);
        double wallSeekMaxStartDistSqr = combatTarget == null
                ? 4.0
                : MoleNavigationHelper.WALL_SEEK_START_MAX_DIST_SQR;
        boolean chasmBlocked = combatTarget != null && MoleTunnelPlanner.isOpenChasmAhead(level, mobPos, primary);
        int directWallDist = (combatTarget != null && horizDistSqr > 4.0)
                ? MolePathingController.getCachedDirectWallDistance(level, mob, runtime, mobPos, primary, wallSeekRange)
                : -1;
        boolean directWallOnPath = directWallDist > 0 && directWallDist <= Math.ceil(Math.sqrt(horizDistSqr));
        if (targetBlock == null && !hasJumplessPath && !readyCarvedClimbAhead && !directWallOnPath
                && runtime.wallSeekDir == null
                && !targetOnIsolatedPillar
                && deltaY >= CARVED_ASCENT_MIN_DELTA_Y
                && (horizDistSqr <= wallSeekMaxStartDistSqr || chasmBlocked)) {
            Direction nearbyWall = MolePathingController.getCachedNearbyUpwardCarveWall(
                    level, mob, runtime, mobPos, destVec, wallSeekRange);
            if (nearbyWall != null) {
                runtime.wallSeekDir = nearbyWall;
                runtime.wallSeekUntilTick = mob.tickCount + 80L;
                runtime.lockedTunnelDir = nearbyWall;
                primary = nearbyWall;
                upwardCarve = MoleTunnelPlanner.shouldUseUpwardRockCarve(level, mob, mobPos, primary, deltaY);
                targetBlock = MoleTunnelPlanner.findTargetBlockForPursuit(
                        level, mob, runtime, mobPos, primary, dx, dz, deltaY, horizDistSqr,
                        upwardCarve, false, destVec);
            }
        }

        boolean holdUnderFloatingPillar = MolePillarHelper.wouldStepUnderFloatingPillar(
                level, mobPos.relative(primary), combatTarget);

        if (targetBlock != null) {
            return executeTunnelBreak(
                    level, mob, state, runtime, mobPos, primary, targetBlock,
                    aliveTicks, upwardCarve, holdUnderFloatingPillar, combatTarget);
        }

        MoleBreakExecutor.clearActiveBreak(level, mob, runtime);
        if (upwardCarve && MoleTunnelPlanner.isCarvedStepJumpReady(level, mob, mobPos, primary)) {
            mob.getNavigation().stop();
            runtime.activelyTunneling = true;
            MoleTunnelPlanner.steerTunnelStep(level, mob, runtime, mobPos, primary, deltaY, true);
        } else if (!hasJumplessPath) {
            mob.getNavigation().stop();
            runtime.activelyTunneling = true;
            if (holdUnderFloatingPillar
                    || (runtime.wallSeekDir == null
                            && !isolatedPillarAhead
                            && !targetOnIsolatedPillar
                            && MoleNavigationHelper.shouldHoldUnderOverheadTarget(horizDistSqr, deltaY))) {
                runtime.holdingPosition = true;
                runtime.lockedTunnelDir = null;
                mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0.0);
            } else {
                MoleTunnelPlanner.steerTunnelStep(level, mob, runtime, mobPos, primary, deltaY, upwardCarve);
            }
        } else {
            runtime.lockedTunnelDir = null;
        }
        return false;
    }

    private static void refreshWallSeekState(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            BlockPos mobPos,
            double deltaY,
            boolean targetOnIsolatedPillar,
            int wallSeekRange
    ) {
        if (runtime.wallSeekDir == null) {
            return;
        }
        boolean hasWallOrCarveAhead =
                MoleTunnelPlanner.shouldUseUpwardRockCarve(level, mob, mobPos, runtime.wallSeekDir, deltaY)
                        || MolePathingController.getCachedDirectWallDistance(
                                level, mob, runtime, mobPos, runtime.wallSeekDir, wallSeekRange) > 0;
        boolean hasProgressOrBreak = runtime.activeBreakPos != null
                || (mob.tickCount - runtime.lastProgressTick <= 40L);
        boolean keepWallSeek = !targetOnIsolatedPillar
                && MoleTunnelPlanner.shouldKeepWallSeek(
                        deltaY, hasWallOrCarveAhead, hasProgressOrBreak, mob.tickCount <= runtime.wallSeekUntilTick);
        if (keepWallSeek && hasProgressOrBreak) {
            runtime.wallSeekUntilTick = mob.tickCount + 80L;
        }
        if (!keepWallSeek) {
            runtime.wallSeekDir = null;
            runtime.wallSeekUntilTick = -1L;
        }
    }

    private static boolean executeTunnelBreak(
            ServerLevel level,
            Mob mob,
            CompoundTag state,
            MoleRuntimeState runtime,
            BlockPos mobPos,
            Direction primary,
            BlockPos targetBlock,
            long aliveTicks,
            boolean upwardCarve,
            boolean holdUnderFloatingPillar,
            @Nullable LivingEntity combatTarget
    ) {
        mob.getNavigation().stop();
        runtime.activelyTunneling = true;
        if (targetBlock.equals(mobPos.below())) {
            mob.getMoveControl().setWantedPosition(mobPos.getX() + 0.5, mobPos.getY(), mobPos.getZ() + 0.5, 1.0);
        } else if (holdUnderFloatingPillar) {
            mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0.0);
        } else {
            MoleTunnelPlanner.steerTunnelStep(level, mob, runtime, mobPos, primary, 0.0, false);
        }
        boolean broke = MoleBreakExecutor.mineBlockStep(level, mob, state, runtime, targetBlock, aliveTicks);
        if (broke) {
            MolePathingController.invalidateWallScanCaches(runtime);
            runtime.consecutiveFailedPathProbes = 0;
            runtime.nextPathProbeTick = computePathProbeTickAfterBreak(runtime.nextPathProbeTick, mob.tickCount);
            boolean settledPillar = combatTarget != null
                    && MolePillarHelper.trySettleIsolatedPillarAbove(level, targetBlock, combatTarget);
            if (!settledPillar) {
                BlockPos carvedStepPos = mobPos.offset(primary.getStepX(), 1, primary.getStepZ());
                if (upwardCarve && targetBlock.equals(carvedStepPos)) {
                    MoleSharedBreakPool.markCarvedUpStep(level, carvedStepPos);
                }
            }
        }
        return broke;
    }

    private static void tickWanderingMining(
            ServerLevel level,
            Mob mob,
            CompoundTag state,
            MoleRuntimeState runtime,
            long aliveTicks
    ) {
        boolean attemptingMove = mob.getNavigation().isInProgress()
                || mob.getMoveControl().hasWanted()
                || Math.abs(mob.zza) > 0.05f;
        if (attemptingMove && mob.horizontalCollision) {
            runtime.wanderObstructedUntilTick = mob.tickCount + WANDER_OBSTRUCT_WINDOW_TICKS;
            runtime.wanderDirection = MolePathingController.resolveWanderDirection(mob);
        }

        if (mob.tickCount > runtime.wanderObstructedUntilTick || runtime.wanderDirection == null) {
            runtime.wanderDirection = null;
            MoleBreakExecutor.clearActiveBreak(level, mob, runtime);
            return;
        }

        Direction dir = runtime.wanderDirection;
        List<BlockPos> candidates = MoleTunnelPlanner.buildHorizontal1x2Candidates(
                MoleTunnelPlanner.resolveFootPos(mob), dir.getStepX(), dir.getStepZ());
        BlockPos obstacle = MoleTunnelPlanner.findFirstBreakable(level, mob, candidates, false);
        if (obstacle == null) {
            MoleBreakExecutor.clearActiveBreak(level, mob, runtime);
            runtime.wanderObstructedUntilTick = -1L;
            runtime.wanderDirection = null;
            return;
        }

        if (mob.horizontalCollision) {
            runtime.wanderObstructedUntilTick = mob.tickCount + WANDER_OBSTRUCT_WINDOW_TICKS;
        }
        mob.getMoveControl().setWantedPosition(
                mob.getX() + dir.getStepX() * 0.8,
                mob.getY(),
                mob.getZ() + dir.getStepZ() * 0.8,
                0.85
        );
        MoleBreakExecutor.mineBlockStep(level, mob, state, runtime, obstacle, aliveTicks);
    }

    @Nullable
    static BlockPos findFirstBreakable(
            ServerLevel level,
            Mob mob,
            List<BlockPos> candidates,
            boolean allowProtected
    ) {
        return MoleTunnelPlanner.findFirstBreakable(level, mob, candidates, allowProtected);
    }

    static boolean isBreakableObstacle(ServerLevel level, Mob mob, BlockPos pos, boolean allowProtected) {
        return MoleTunnelPlanner.isBreakableObstacle(level, mob, pos, allowProtected);
    }

    static boolean mineBlockStep(
            ServerLevel level,
            Mob mob,
            CompoundTag state,
            MoleRuntimeState runtime,
            BlockPos targetPos,
            long aliveTicks
    ) {
        return MoleBreakExecutor.mineBlockStep(level, mob, state, runtime, targetPos, aliveTicks);
    }
}
