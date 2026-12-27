package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

/**
 * Coordinates idle ore vein discovery, vein locking, unreachable-vein blacklisting,
 * and post-vein rest cooldowns for {@link MoleMiningController}.
 */
final class MoleOreController {

    private MoleOreController() {
    }

    static void clearOreState(MoleRuntimeState runtime) {
        runtime.targetOrePos = null;
        runtime.activeVeinBlocks.clear();
        runtime.activeVeinBlocksBroken = 0;
        runtime.oreStuckTicks = 0;
        runtime.oreNoProgressTicks = 0;
        runtime.lastOreDistSqr = Double.MAX_VALUE;
    }

    static boolean isTargetingOre(MoleRuntimeState runtime) {
        return runtime.targetOrePos != null || !runtime.activeVeinBlocks.isEmpty();
    }

    static boolean tickIdleOreMining(
            ServerLevel level,
            Mob mob,
            CompoundTag state,
            MoleRuntimeState runtime,
            long aliveTicks
    ) {
        if (!runtime.activeVeinBlocks.isEmpty()) {
            boolean oreTimedOut = runtime.oreStuckTicks >= MoleOreHelper.ORE_UNREACHABLE_TIMEOUT_TICKS
                    || runtime.oreNoProgressTicks >= MoleOreHelper.ORE_HARD_NO_PROGRESS_TIMEOUT_TICKS;
            if (oreTimedOut && runtime.activeVeinBlocksBroken == 0) {
                ignoreUnreachableOreVein(mob, runtime);
                BlockPos altSeed = MoleOreHelper.findNearestOre(
                        level, mob.blockPosition(), runtime.ignoredOresUntilTick, mob.tickCount);
                if (!startOreVeinLock(level, mob, runtime, altSeed)) {
                    return false;
                }
            } else if (runtime.targetOrePos == null
                    || !level.isLoaded(runtime.targetOrePos)
                    || !MoleOreHelper.isOreBlock(level.getBlockState(runtime.targetOrePos))
                    || oreTimedOut) {
                advanceOreVeinTarget(level, mob, runtime, runtime.targetOrePos);
            }
            if (runtime.targetOrePos == null) {
                return false;
            }
        } else {
            runtime.targetOrePos = null;
            if (runtime.nextOreSearchTick >= 0L && mob.tickCount < runtime.nextOreSearchTick) {
                return false;
            }
            boolean periodicScan = runtime.lastOreScanTick < 0L
                    || MoleOreHelper.isOreScanTick(mob.tickCount, mob.getId());
            if (periodicScan) {
                runtime.lastOreScanTick = mob.tickCount;
                BlockPos seed = MoleOreHelper.findNearestOre(
                        level, mob.blockPosition(), runtime.ignoredOresUntilTick, mob.tickCount);
                if (!startOreVeinLock(level, mob, runtime, seed)) {
                    runtime.nextOreSearchTick = mob.tickCount + (MoleOreHelper.ORE_SCAN_INTERVAL_TICKS * 2L);
                }
            }
            if (runtime.targetOrePos == null) {
                return false;
            }
        }

        BlockPos orePos = runtime.targetOrePos;
        double ox = orePos.getX() + 0.5;
        double oy = orePos.getY();
        double oz = orePos.getZ() + 0.5;
        double distSqr = mob.distanceToSqr(ox, orePos.getY() + 0.5, oz);
        mob.getLookControl().setLookAt(ox, orePos.getY() + 0.5, oz, 30.0f, 30.0f);

        if (distSqr < runtime.lastOreDistSqr - 0.1) {
            runtime.lastOreDistSqr = distSqr;
            runtime.oreStuckTicks = 0;
            runtime.oreNoProgressTicks = 0;
        } else {
            runtime.oreNoProgressTicks++;
            if (runtime.activeBreakPos != null) {
                runtime.oreStuckTicks = 0;
            } else {
                runtime.oreStuckTicks++;
            }
        }

        if (distSqr <= MoleTunnelPlanner.MAX_BREAK_REACH_SQR
                && MoleTunnelPlanner.isBreakableObstacle(level, mob, orePos, true)) {
            BlockPos mobPos = MoleTunnelPlanner.resolveFootPos(mob);
            Direction dir = MoleNavigationHelper.chooseCardinalWithHysteresis(
                    ox - mob.getX(), oz - mob.getZ(), runtime.lockedTunnelDir);
            double deltaY = oy - mob.getY();
            boolean blockedFront = MoleTunnelPlanner.findFirstBreakable(
                    level,
                    mob,
                    MoleTunnelPlanner.buildTargetTunnelCandidates(
                            mobPos, dir.getStepX(), dir.getStepZ(), deltaY, distSqr, false, true),
                    false
            ) != null;
            boolean inDirectReachWithoutWall = !blockedFront
                    || orePos.equals(mobPos.offset(dir.getStepX(), 0, dir.getStepZ()))
                    || orePos.equals(mobPos.offset(dir.getStepX(), 1, dir.getStepZ()))
                    || orePos.equals(mobPos.offset(dir.getStepX(), 2, dir.getStepZ()))
                    || (orePos.getX() == mobPos.getX() && orePos.getZ() == mobPos.getZ());
            if (inDirectReachWithoutWall) {
                mob.getNavigation().stop();
                runtime.activelyTunneling = true;
                boolean broke = MoleBreakExecutor.mineBlockStep(level, mob, state, runtime, orePos, aliveTicks);
                if (broke) {
                    runtime.activeVeinBlocksBroken++;
                    advanceOreVeinTarget(level, mob, runtime, orePos);
                }
                return true;
            }
        }

        boolean brokeStep = MoleMiningController.tickTargetedDestination(
                level, mob, state, runtime, aliveTicks, ox, oy, oz, null);
        if (brokeStep && !MoleOreHelper.isOreBlock(level.getBlockState(orePos))) {
            runtime.activeVeinBlocksBroken++;
            advanceOreVeinTarget(level, mob, runtime, orePos);
        }
        return true;
    }

    private static boolean startOreVeinLock(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            @Nullable BlockPos seed
    ) {
        if (seed == null) {
            return false;
        }
        runtime.activeVeinBlocks.clear();
        runtime.activeVeinBlocksBroken = 0;
        runtime.wallSeekDir = null;
        runtime.wallSeekUntilTick = -1L;
        runtime.activeVeinBlocks.addAll(
                MoleOreHelper.collectConnectedVein(level, seed, MoleOreHelper.MAX_VEIN_BLOCKS)
        );
        if (!runtime.activeVeinBlocks.isEmpty()) {
            advanceOreVeinTarget(level, mob, runtime, null);
            return runtime.targetOrePos != null;
        }
        return false;
    }

    private static void ignoreUnreachableOreVein(Mob mob, MoleRuntimeState runtime) {
        long ignoreUntil = mob.tickCount + MoleOreHelper.ORE_IGNORE_DURATION_TICKS;
        for (BlockPos badPos : runtime.activeVeinBlocks) {
            runtime.ignoredOresUntilTick.put(badPos.asLong(), ignoreUntil);
        }
        clearOreState(runtime);
        runtime.lockedTunnelDir = null;
        runtime.wallSeekDir = null;
        runtime.wallSeekUntilTick = -1L;
    }

    private static void advanceOreVeinTarget(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            @Nullable BlockPos completedOrSkippedPos
    ) {
        if (completedOrSkippedPos != null) {
            runtime.activeVeinBlocks.remove(completedOrSkippedPos);
        }
        runtime.targetOrePos = MoleOreHelper.selectNearestRemainingVeinBlock(level, mob, runtime.activeVeinBlocks);
        runtime.oreStuckTicks = 0;
        runtime.oreNoProgressTicks = 0;
        runtime.lastOreDistSqr = Double.MAX_VALUE;
        if (runtime.targetOrePos == null) {
            runtime.activeVeinBlocks.clear();
            runtime.lockedTunnelDir = null;
            runtime.wallSeekDir = null;
            runtime.wallSeekUntilTick = -1L;
            if (runtime.activeVeinBlocksBroken > 0) {
                runtime.nextOreSearchTick = mob.tickCount + MoleOreHelper.computePostVeinCooldownTicks(mob.getRandom());
            }
            runtime.activeVeinBlocksBroken = 0;
        }
    }
}
