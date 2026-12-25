package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Assists Mole navigation with entering, ascending, and topping out of ladders cleanly.
 */
public final class MoleLadderHelper {

    public static final int LADDER_SCAN_RADIUS = 5;
    public static final int LADDER_SCAN_INTERVAL_TICKS = 8;
    public static final double CLIMB_UP_SPEED = 0.21;
    public static final double STEP_ONTO_LEDGE_SPEED = 0.12;
    private static final double MIN_CLIMB_DELTA_Y = 0.35;
    private static final double MIN_SEARCH_DELTA_Y = 1.0;

    private MoleLadderHelper() {
    }

    public static boolean shouldClimbUp(double mobY, double targetY) {
        return targetY > mobY + MIN_CLIMB_DELTA_Y;
    }

    public static boolean shouldDescendLadder(double mobY, double targetY) {
        return targetY < mobY - MIN_SEARCH_DELTA_Y;
    }

    public static boolean isLocallyBlockedBelowTarget(Mob mob, LivingEntity target) {
        if (target.getY() <= mob.getY() + MIN_SEARCH_DELTA_Y) {
            return false;
        }
        Path path = mob.getNavigation().getPath();
        if (path == null || !path.canReach()) {
            return true;
        }
        if (mob.horizontalCollision) {
            Node end = path.getEndNode();
            return end == null || end.y <= mob.getBlockY() + 1;
        }
        return false;
    }

    /**
     * Applies upward ladder climb physics while on a climbable block, or guides over top rim.
     *
     * @return direction toward the top landing when actively climbing up, or {@code null}
     */
    @Nullable
    public static Direction tickActiveClimb(Mob mob, LivingEntity target) {
        if (!mob.onClimbable()) {
            return null;
        }
        if (shouldClimbUp(mob.getY(), target.getY())) {
            mob.setJumping(true);
            BlockPos pos = mob.blockPosition();
            BlockState feet = mob.getFeetBlockState();
            Direction intoWall = resolveStepOverDirection(feet, mob.getX(), mob.getZ(), target.getX(), target.getZ());

            double targetX = pos.getX() + 0.5 + intoWall.getStepX() * 0.45;
            double targetZ = pos.getZ() + 0.5 + intoWall.getStepZ() * 0.45;
            mob.getMoveControl().setWantedPosition(targetX, mob.getY() + 1.0, targetZ, 1.0);

            Vec3 vel = mob.getDeltaMovement();
            double vx = vel.x;
            double vz = vel.z;
            boolean atTopRung = !mob.level().getBlockState(pos.above()).is(BlockTags.CLIMBABLE);
            if (atTopRung && mob.getY() - pos.getY() >= 0.45) {
                vx = intoWall.getStepX() * STEP_ONTO_LEDGE_SPEED;
                vz = intoWall.getStepZ() * STEP_ONTO_LEDGE_SPEED;
            }
            mob.setDeltaMovement(vx, Math.max(vel.y, CLIMB_UP_SPEED), vz);
            return intoWall;
        }
        if (shouldDescendLadder(mob.getY(), target.getY())) {
            mob.setJumping(false);
        }
        return null;
    }

    /**
     * Nudges the mob forward for 1-2 ticks right after exiting the top rung so it lands on top cleanly.
     */
    public static void finishTopOut(Mob mob, Direction stepDirection, LivingEntity target) {
        BlockPos landing = mob.blockPosition().relative(stepDirection);
        mob.getMoveControl().setWantedPosition(landing.getX() + 0.5, target.getY(), landing.getZ() + 0.5, 1.0);
        Vec3 vel = mob.getDeltaMovement();
        mob.setDeltaMovement(
                stepDirection.getStepX() * STEP_ONTO_LEDGE_SPEED,
                Math.max(vel.y, 0.04),
                stepDirection.getStepZ() * STEP_ONTO_LEDGE_SPEED
        );
    }

    @Nullable
    public static BlockPos findNearbyUpwardLadder(Mob mob, LivingEntity target) {
        Level level = mob.level();
        BlockPos origin = mob.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos bestPos = null;
        double bestScore = Double.MAX_VALUE;

        int minX = origin.getX() - LADDER_SCAN_RADIUS;
        int maxX = origin.getX() + LADDER_SCAN_RADIUS;
        int minZ = origin.getZ() - LADDER_SCAN_RADIUS;
        int maxZ = origin.getZ() + LADDER_SCAN_RADIUS;
        int minY = origin.getY() - 1;
        int maxY = origin.getY() + 2;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                BlockPos columnEntry = null;
                for (int y = minY; y <= maxY; y++) {
                    cursor.set(x, y, z);
                    if (level.getBlockState(cursor).is(BlockTags.CLIMBABLE)) {
                        columnEntry = cursor.immutable();
                        break;
                    }
                }
                if (columnEntry == null) {
                    continue;
                }
                BlockPos top = findClimbTop(level, columnEntry);
                if (top.getY() <= mob.getBlockY()) {
                    continue;
                }
                double topDistToTarget = Math.abs(target.getY() - (top.getY() + 1.0)) * 4.0;
                double entryScore = computeLadderScore(mob, columnEntry, topDistToTarget);
                if (entryScore < bestScore && isLadderApproachable(level, mob, columnEntry)) {
                    bestScore = entryScore;
                    bestPos = columnEntry;
                    continue;
                }
                if (columnEntry.getY() < origin.getY()) {
                    BlockPos feetEntry = new BlockPos(x, origin.getY(), z);
                    double feetScore = computeLadderScore(mob, feetEntry, topDistToTarget);
                    if (feetScore < bestScore
                            && level.getBlockState(feetEntry).is(BlockTags.CLIMBABLE)
                            && isLadderApproachable(level, mob, feetEntry)) {
                        bestScore = feetScore;
                        bestPos = feetEntry;
                    }
                }
            }
        }
        return bestPos;
    }

    private static double computeLadderScore(Mob mob, BlockPos ladderPos, double topDistToTarget) {
        double distToMob = mob.distanceToSqr(ladderPos.getX() + 0.5, ladderPos.getY(), ladderPos.getZ() + 0.5);
        return distToMob + topDistToTarget;
    }

    private static boolean isLadderApproachable(Level level, Mob mob, BlockPos ladderPos) {
        BlockPos mobPos = mob.blockPosition();
        if (mobPos.distManhattan(ladderPos) <= 1 && mobPos.getY() == ladderPos.getY()) {
            return true;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        Path path = mob.getNavigation().createPath(ladderPos, 0);
        return MoleNavigationHelper.isJumplessPathValid(serverLevel, mob, path, Vec3.atCenterOf(ladderPos));
    }

    private static BlockPos findClimbTop(Level level, BlockPos start) {
        BlockPos.MutableBlockPos cursor = start.mutable();
        int maxSteps = 32;
        while (maxSteps-- > 0) {
            cursor.move(Direction.UP);
            if (!level.getBlockState(cursor).is(BlockTags.CLIMBABLE)) {
                cursor.move(Direction.DOWN);
                break;
            }
        }
        return cursor.immutable();
    }

    private static Direction resolveStepOverDirection(
            BlockState feetState,
            double mobX,
            double mobZ,
            double targetX,
            double targetZ
    ) {
        if (feetState.hasProperty(LadderBlock.FACING)) {
            return feetState.getValue(LadderBlock.FACING).getOpposite();
        }
        double dx = targetX - mobX;
        double dz = targetZ - mobZ;
        if (Mth.abs((float) dx) >= Mth.abs((float) dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
