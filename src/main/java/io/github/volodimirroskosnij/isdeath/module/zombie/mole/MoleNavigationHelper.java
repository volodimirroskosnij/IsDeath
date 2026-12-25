package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Pure and world-aware navigation helpers for jumpless Mole movement,
 * anti-zigzag cardinal tunnel locking, and centerline steering.
 */
public final class MoleNavigationHelper {

    public static final double AXIS_SWITCH_HYSTERESIS_BLOCKS = 2.0;
    public static final double ALIGNED_SWITCH_THRESHOLD = 0.65;
    public static final double MAX_PATH_DETOUR_MULTIPLIER = 1.65;
    public static final double MAX_PATH_DETOUR_CONSTANT = 6.0;
    public static final int MAX_WALL_SEEK_RANGE = 20;
    public static final double WALL_SEEK_START_MAX_DIST_SQR = 49.0;
    private static final double VANILLA_STEP_UP_HEIGHT = 0.6;
    private static final double CARVED_STEP_MAX_SOLID_BASE_HEIGHT = 1.01;

    private MoleNavigationHelper() {
    }

    /**
     * Picks the primary horizontal cardinal direction with axis-switch hysteresis so
     * diagonal movement commits cleanly to straight tunnel segments instead of zigzagging.
     */
    public static Direction chooseCardinalWithHysteresis(
            double dx,
            double dz,
            @Nullable Direction currentLocked
    ) {
        double absX = Math.abs(dx);
        double absZ = Math.abs(dz);
        Direction natural = absX >= absZ
                ? (dx >= 0.0 ? Direction.EAST : Direction.WEST)
                : (dz >= 0.0 ? Direction.SOUTH : Direction.NORTH);

        if (currentLocked == null || !currentLocked.getAxis().isHorizontal()) {
            return natural;
        }

        if (currentLocked.getAxis() == Direction.Axis.X) {
            double forward = dx * currentLocked.getStepX();
            if (forward < -0.35) {
                return natural;
            }
            if (absX < ALIGNED_SWITCH_THRESHOLD && absZ >= ALIGNED_SWITCH_THRESHOLD) {
                return dz >= 0.0 ? Direction.SOUTH : Direction.NORTH;
            }
            if (absZ >= absX + AXIS_SWITCH_HYSTERESIS_BLOCKS && absZ >= AXIS_SWITCH_HYSTERESIS_BLOCKS) {
                return dz >= 0.0 ? Direction.SOUTH : Direction.NORTH;
            }
            return currentLocked;
        }

        double forward = dz * currentLocked.getStepZ();
        if (forward < -0.35) {
            return natural;
        }
        if (absZ < ALIGNED_SWITCH_THRESHOLD && absX >= ALIGNED_SWITCH_THRESHOLD) {
            return dx >= 0.0 ? Direction.EAST : Direction.WEST;
        }
        if (absX >= absZ + AXIS_SWITCH_HYSTERESIS_BLOCKS && absX >= AXIS_SWITCH_HYSTERESIS_BLOCKS) {
            return dx >= 0.0 ? Direction.EAST : Direction.WEST;
        }
        return currentLocked;
    }

    /**
     * Computes a block-centerline target one step ahead in {@code stepDir} at {@code targetY}.
     */
    public static Vec3 computeCenteredStepTarget(BlockPos mobPos, Direction stepDir, double targetY) {
        return new Vec3(
                mobPos.getX() + 0.5 + stepDir.getStepX(),
                targetY,
                mobPos.getZ() + 0.5 + stepDir.getStepZ()
        );
    }

    /**
     * Returns {@code true} only if {@code path} reaches {@code dest} cleanly without giant detours
     * and without any step-up node requiring a forbidden ground jump onto a solid full cube.
     */
    public static boolean isJumplessPathValid(
            ServerLevel level,
            Mob mob,
            @Nullable Path path,
            Vec3 dest
    ) {
        if (path == null || !path.canReach()) {
            return false;
        }
        int count = path.getNodeCount();
        if (count <= 0) {
            return false;
        }

        double directDist = Math.sqrt(mob.distanceToSqr(dest.x, dest.y, dest.z));
        if (count > directDist * MAX_PATH_DETOUR_MULTIPLIER + MAX_PATH_DETOUR_CONSTANT) {
            return false;
        }

        for (int i = 1; i < count; i++) {
            Node prev = path.getNode(i - 1);
            Node curr = path.getNode(i);
            if (curr.y <= prev.y) {
                continue;
            }
            if (curr.y - prev.y > 1) {
                return false;
            }
            if (!isAllowedStepUp(level, prev, curr)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns {@code true} when {@code path} moves generally forward toward {@code dest} without
     * an initial backward reversal or a steep cliff drop (> 3 blocks) behind a barricade.
     */
    public static boolean isForwardGentlePath(Mob mob, @Nullable Path path, Vec3 dest) {
        if (path == null || !path.canReach()) {
            return false;
        }
        int count = path.getNodeCount();
        if (count < 2) {
            return true;
        }
        double toDestX = dest.x - mob.getX();
        double toDestZ = dest.z - mob.getZ();
        if (toDestX * toDestX + toDestZ * toDestZ > 1.0) {
            Node step = path.getNode(1);
            double stepX = (step.x + 0.5) - mob.getX();
            double stepZ = (step.z + 0.5) - mob.getZ();
            if (stepX * toDestX + stepZ * toDestZ < -0.25) {
                return false;
            }
        }
        for (int i = 1; i < count; i++) {
            if (path.getNode(i - 1).y - path.getNode(i).y > 3) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllowedStepUp(ServerLevel level, Node prev, Node curr) {
        BlockPos prevPos = new BlockPos(prev.x, prev.y, prev.z);
        BlockPos currPos = new BlockPos(curr.x, curr.y, curr.z);
        if (level.getBlockState(prevPos).is(BlockTags.CLIMBABLE)
                || level.getBlockState(currPos).is(BlockTags.CLIMBABLE)) {
            return true;
        }

        BlockPos stepBasePos = currPos.below();
        if (MoleSharedBreakPool.isCarvedUpStep(level, currPos)
                || MoleSharedBreakPool.isCarvedUpStep(level, stepBasePos)) {
            if (isCarvedStepValidForPath(level, currPos, stepBasePos)) {
                return true;
            }
            MoleSharedBreakPool.removeCarvedUpStep(level, currPos);
            MoleSharedBreakPool.removeCarvedUpStep(level, stepBasePos);
        }

        BlockState stepState = level.getBlockState(stepBasePos);
        if (stepState.getBlock() instanceof StairBlock) {
            return true;
        }
        // Fluids have empty collision shape; Moles walk along the floor instead of swimming up
        if (!stepState.getFluidState().isEmpty()) {
            return false;
        }
        VoxelShape shape = stepState.getCollisionShape(level, stepBasePos);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= VANILLA_STEP_UP_HEIGHT;
    }

    private static boolean isCarvedStepValidForPath(ServerLevel level, BlockPos currPos, BlockPos stepBasePos) {
        if (!level.isLoaded(stepBasePos) || !level.isLoaded(currPos.above())) {
            return false;
        }
        VoxelShape baseShape = level.getBlockState(stepBasePos).getCollisionShape(level, stepBasePos);
        if (baseShape.isEmpty() || baseShape.max(Direction.Axis.Y) > CARVED_STEP_MAX_SOLID_BASE_HEIGHT) {
            return false;
        }
        VoxelShape feetShape = level.getBlockState(currPos).getCollisionShape(level, currPos);
        if (!feetShape.isEmpty() && feetShape.max(Direction.Axis.Y) > VANILLA_STEP_UP_HEIGHT) {
            return false;
        }
        return level.getBlockState(currPos.above()).getCollisionShape(level, currPos.above()).isEmpty();
    }

    /**
     * Returns {@code true} when target sits directly overhead over open air/fluid so pacing back and forth is futile.
     */
    public static boolean shouldHoldUnderOverheadTarget(double horizDistSqr, double deltaY) {
        return deltaY >= 2.0 && horizDistSqr <= 1.44;
    }

    /**
     * Searches horizontally up to {@code maxRange} blocks for a nearby solid bank or cave wall tall enough
     * to carve {@code 1x3} stairs upward toward an overhead target, preferring closer walls toward {@code destVec}.
     */
    @Nullable
    public static Direction findNearbyUpwardCarveWall(
            ServerLevel level,
            BlockPos mobPos,
            Vec3 destVec,
            int maxRange
    ) {
        Direction bestDir = null;
        double bestScore = Double.MAX_VALUE;
        double toDestX = destVec.x - (mobPos.getX() + 0.5);
        double toDestZ = destVec.z - (mobPos.getZ() + 0.5);

        for (Direction dir : Direction.Plane.HORIZONTAL) {
            int wallStep = findWallDistance(level, mobPos, dir, maxRange);
            if (wallStep <= 0) {
                continue;
            }
            double alignBonus = (dir.getStepX() * toDestX + dir.getStepZ() * toDestZ) * 0.08;
            double score = wallStep - alignBonus;
            if (score < bestScore) {
                bestScore = score;
                bestDir = dir;
            }
        }
        return bestDir;
    }

    /**
     * Returns step distance ({@code 1..maxRange}) to the first climbable wall along {@code dir}, or {@code -1}.
     */
    public static int findWallDistance(ServerLevel level, BlockPos mobPos, Direction dir, int maxRange) {
        int curY = mobPos.getY();
        for (int step = 1; step <= maxRange; step++) {
            BlockPos check = new BlockPos(
                    mobPos.getX() + dir.getStepX() * step,
                    curY,
                    mobPos.getZ() + dir.getStepZ() * step
            );
            if (!level.isLoaded(check)) {
                return -1;
            }
            int solidCount = 0;
            boolean hasElevatedWall = false;
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos slice = check.above(dy);
                BlockState s = level.getBlockState(slice);
                if (!s.isAir()
                        && !s.getCollisionShape(level, slice).isEmpty()
                        && s.getDestroySpeed(level, slice) >= 0.0f
                        && !MoleMiningController.isProtectedMovementBlock(s)) {
                    solidCount++;
                    if (dy >= 1) {
                        hasElevatedWall = true;
                    }
                }
            }
            if (hasElevatedWall
                    && solidCount >= 2
                    && check.getY() + 1 >= mobPos.getY()
                    && !MolePillarHelper.isIsolatedColumn(level, check, 2)) {
                return step;
            }
            // Passage up to this distance must stay walkable (passable at curY and curY+1, solid floor or gentle -1 slope below)
            VoxelShape feetShape = level.getBlockState(check).getCollisionShape(level, check);
            boolean feetPassable = feetShape.isEmpty() || feetShape.max(Direction.Axis.Y) <= VANILLA_STEP_UP_HEIGHT;
            if (!feetPassable || !level.getBlockState(check.above()).getCollisionShape(level, check.above()).isEmpty()) {
                return -1;
            }
            if (!level.getBlockState(check.below()).getCollisionShape(level, check.below()).isEmpty()) {
                continue;
            }
            if (curY > mobPos.getY() - 2
                    && !level.getBlockState(check.below(2)).getCollisionShape(level, check.below(2)).isEmpty()) {
                curY--;
                continue;
            }
            return -1;
        }
        return -1;
    }
}
