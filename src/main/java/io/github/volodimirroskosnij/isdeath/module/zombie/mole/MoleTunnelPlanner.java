package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Tunnel candidate selection, carved-step readiness, obstacle filtering, and step steering
 * for {@link MoleMiningController}.
 */
final class MoleTunnelPlanner {

    static final double MAX_BREAK_REACH_SQR = 9.0;
    static final double CARVED_ASCENT_MIN_DELTA_Y = 2.0;

    private static final double DIRECT_OVERHEAD_OR_UNDER_DIST_SQR = 1.44;
    private static final double VERTICAL_STEP_THRESHOLD = 1.0;
    private static final double RECLIMB_CARVED_MIN_DELTA_Y = 0.8;
    private static final int CARVED_JUMP_ALLOW_WINDOW_TICKS = 8;

    private MoleTunnelPlanner() {
    }

    static BlockPos resolveFootPos(Mob mob) {
        return BlockPos.containing(mob.getX(), mob.getY() + 0.2, mob.getZ());
    }

    static boolean isProtectedMovementBlock(BlockState state) {
        return state.is(BlockTags.CLIMBABLE)
                || state.is(BlockTags.STAIRS)
                || state.is(BlockTags.SLABS)
                || state.getBlock() instanceof LadderBlock
                || state.getBlock() instanceof ScaffoldingBlock
                || state.getBlock() instanceof StairBlock
                || state.getBlock() instanceof SlabBlock;
    }

    static List<BlockPos> buildTargetTunnelCandidates(
            BlockPos mobPos,
            int stepX,
            int stepZ,
            double deltaY,
            double horizDistSqr,
            boolean upwardRockCarveMode,
            boolean allowDownhillStepFloor
    ) {
        if (upwardRockCarveMode && deltaY >= RECLIMB_CARVED_MIN_DELTA_Y) {
            return List.of(
                    mobPos.offset(0, 2, 0),
                    mobPos.offset(stepX, 2, stepZ),
                    mobPos.offset(stepX, 1, stepZ)
            );
        }
        if (deltaY >= VERTICAL_STEP_THRESHOLD) {
            return List.of(
                    mobPos.offset(stepX, 2, stepZ),
                    mobPos.offset(stepX, 1, stepZ),
                    mobPos.offset(stepX, 0, stepZ)
            );
        }
        if (deltaY <= -VERTICAL_STEP_THRESHOLD) {
            if (horizDistSqr <= DIRECT_OVERHEAD_OR_UNDER_DIST_SQR && deltaY <= -1.5) {
                return List.of(
                        mobPos.offset(0, -1, 0),
                        mobPos.offset(stepX, 1, stepZ),
                        mobPos.offset(stepX, 0, stepZ),
                        mobPos.offset(stepX, -1, stepZ)
                );
            }
            if (allowDownhillStepFloor) {
                return List.of(
                        mobPos.offset(stepX, 1, stepZ),
                        mobPos.offset(stepX, 0, stepZ),
                        mobPos.offset(stepX, -1, stepZ)
                );
            }
        }
        return buildHorizontal1x2Candidates(mobPos, stepX, stepZ);
    }

    static List<BlockPos> buildHorizontal1x2Candidates(BlockPos mobPos, int stepX, int stepZ) {
        return List.of(
                mobPos.offset(stepX, 1, stepZ),
                mobPos.offset(stepX, 0, stepZ)
        );
    }

    static boolean shouldKeepWallSeek(
            double deltaY,
            boolean hasWallOrCarveAhead,
            boolean hasRecentProgressOrBreak,
            boolean withinGraceWindow
    ) {
        return deltaY >= 1.5
                && hasWallOrCarveAhead
                && (hasRecentProgressOrBreak || withinGraceWindow);
    }

    static boolean shouldUseUpwardRockCarve(
            ServerLevel level,
            Mob mob,
            BlockPos mobPos,
            Direction primary,
            double deltaY
    ) {
        if (deltaY < RECLIMB_CARVED_MIN_DELTA_Y) {
            return false;
        }
        BlockPos stepTarget = mobPos.offset(primary.getStepX(), 1, primary.getStepZ());
        if (MoleSharedBreakPool.isCarvedUpStep(level, stepTarget)) {
            return true;
        }
        if (deltaY < CARVED_ASCENT_MIN_DELTA_Y) {
            return false;
        }
        List<BlockPos> upperBlocks = List.of(
                mobPos.offset(0, 2, 0),
                mobPos.offset(primary.getStepX(), 2, primary.getStepZ()),
                stepTarget
        );
        return findFirstBreakable(level, mob, upperBlocks, false) != null;
    }

    static boolean isCarvedStepJumpReady(
            ServerLevel level,
            Mob mob,
            BlockPos mobPos,
            Direction primary
    ) {
        BlockPos stepBase = mobPos.relative(primary);
        BlockPos carvedStep = stepBase.above();
        if (!MoleSharedBreakPool.isCarvedUpStep(level, carvedStep)) {
            return false;
        }
        VoxelShape stepShape = level.getBlockState(stepBase).getCollisionShape(level, stepBase);
        if (stepShape.isEmpty() || stepShape.max(Direction.Axis.Y) > 1.01) {
            return false;
        }
        return level.getBlockState(mobPos.offset(0, 2, 0)).getCollisionShape(level, mobPos.offset(0, 2, 0)).isEmpty()
                && level.getBlockState(carvedStep).getCollisionShape(level, carvedStep).isEmpty()
                && level.getBlockState(carvedStep.above()).getCollisionShape(level, carvedStep.above()).isEmpty();
    }

    static boolean isOpenChasmAhead(ServerLevel level, BlockPos mobPos, Direction dir) {
        BlockPos ahead = mobPos.relative(dir);
        return level.getBlockState(ahead.below()).getCollisionShape(level, ahead.below()).isEmpty()
                && level.getBlockState(ahead.below(2)).getCollisionShape(level, ahead.below(2)).isEmpty();
    }

    private static boolean shouldAllowDownhillStepFloor(
            ServerLevel level,
            BlockPos mobPos,
            Direction primary,
            double horizDistSqr
    ) {
        if (horizDistSqr <= 4.0) {
            return true;
        }
        BlockPos ahead = mobPos.relative(primary);
        if (!level.canSeeSky(mobPos.above(2)) || !level.canSeeSky(ahead.above(2))) {
            return true;
        }
        return !level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty()
                || !level.getBlockState(ahead.above()).getCollisionShape(level, ahead.above()).isEmpty();
    }

    @Nullable
    static BlockPos findTargetBlockForPursuit(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            BlockPos mobPos,
            Direction primary,
            double dx,
            double dz,
            double deltaY,
            double horizDistSqr,
            boolean upwardCarve,
            boolean isolatedPillarAhead,
            Vec3 destVec
    ) {
        if (mob.horizontalCollision && !isolatedPillarAhead) {
            BlockPos insideObstacle = findTallBlockingInsideCell(level, mob, mobPos, false);
            if (insideObstacle != null) {
                return insideObstacle;
            }
        }

        List<BlockPos> primaryCandidates;
        if (isolatedPillarAhead) {
            primaryCandidates = List.of(
                    mobPos.offset(primary.getStepX(), 1, primary.getStepZ()),
                    mobPos.offset(primary.getStepX(), 0, primary.getStepZ())
            );
        } else {
            boolean allowDownhillFloor = deltaY <= -VERTICAL_STEP_THRESHOLD
                    && shouldAllowDownhillStepFloor(level, mobPos, primary, horizDistSqr);
            primaryCandidates = buildTargetTunnelCandidates(
                    mobPos, primary.getStepX(), primary.getStepZ(), deltaY, horizDistSqr, upwardCarve, allowDownhillFloor);
        }

        BlockPos candidate = findFirstBreakable(level, mob, primaryCandidates, false);
        if (candidate != null) {
            return candidate;
        }

        if (mob.horizontalCollision && !isolatedPillarAhead) {
            Direction secondary = Math.abs(dx) >= Math.abs(dz)
                    ? (dz >= 0.0 ? Direction.SOUTH : Direction.NORTH)
                    : (dx >= 0.0 ? Direction.EAST : Direction.WEST);
            BlockPos diag = mobPos.offset(
                    primary.getStepX() + secondary.getStepX(), 0, primary.getStepZ() + secondary.getStepZ());
            List<BlockPos> cornerCandidates = List.of(diag.above(), diag);
            candidate = findFirstBreakable(level, mob, cornerCandidates, false);
            if (candidate != null) {
                return candidate;
            }
            candidate = findFirstBreakable(
                    level,
                    mob,
                    buildTargetTunnelCandidates(
                            mobPos, secondary.getStepX(), secondary.getStepZ(), deltaY, horizDistSqr, upwardCarve, true),
                    false
            );
            if (candidate != null) {
                return candidate;
            }
        }

        if (MolePathingController.isDeadEnded(level, mob, runtime, destVec)) {
            if (mob.horizontalCollision && !isolatedPillarAhead) {
                BlockPos insideProtected = findTallBlockingInsideCell(level, mob, mobPos, true);
                if (insideProtected != null) {
                    return insideProtected;
                }
            }
            return findFirstBreakable(level, mob, primaryCandidates, true);
        }
        return null;
    }

    @Nullable
    private static BlockPos findTallBlockingInsideCell(
            ServerLevel level,
            Mob mob,
            BlockPos mobPos,
            boolean allowProtected
    ) {
        for (BlockPos pos : List.of(mobPos.above(), mobPos)) {
            if (!isBreakableObstacle(level, mob, pos, allowProtected)) {
                continue;
            }
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.6) {
                return pos;
            }
        }
        return null;
    }

    @Nullable
    static BlockPos findFirstBreakable(
            ServerLevel level,
            Mob mob,
            List<BlockPos> candidates,
            boolean allowProtected
    ) {
        for (BlockPos pos : candidates) {
            if (isBreakableObstacle(level, mob, pos, allowProtected)) {
                return pos;
            }
        }
        return null;
    }

    static boolean isBreakableObstacle(
            ServerLevel level,
            Mob mob,
            BlockPos pos,
            boolean allowProtected
    ) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING) || !level.isLoaded(pos)) {
            return false;
        }
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        if (mob.distanceToSqr(cx, cy, cz) > MAX_BREAK_REACH_SQR) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        if (state.getDestroySpeed(level, pos) < 0.0f) {
            return false;
        }
        return allowProtected || !isProtectedMovementBlock(state);
    }

    static void steerTunnelStep(
            ServerLevel level,
            Mob mob,
            MoleRuntimeState runtime,
            BlockPos mobPos,
            Direction stepDir,
            double deltaY,
            boolean upwardCarveMode
    ) {
        boolean carvedStepReady = upwardCarveMode
                && deltaY >= RECLIMB_CARVED_MIN_DELTA_Y
                && isCarvedStepJumpReady(level, mob, mobPos, stepDir);

        double targetY = carvedStepReady
                ? mobPos.getY() + 1.0
                : (deltaY <= -VERTICAL_STEP_THRESHOLD ? mobPos.getY() - 1.0 : mobPos.getY());

        if (carvedStepReady) {
            runtime.allowCarvedJumpUntilTick = mob.tickCount + CARVED_JUMP_ALLOW_WINDOW_TICKS;
        }

        Vec3 stepTarget = MoleNavigationHelper.computeCenteredStepTarget(mobPos, stepDir, targetY);
        mob.getMoveControl().setWantedPosition(stepTarget.x, stepTarget.y, stepTarget.z, 1.0);
    }
}
