package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Detects isolated vertical {@code 1x1} pillars under elevated combat targets and settles
 * the supported column downward step-by-step without turning blocks into drops or touching unbreakables.
 */
public final class MolePillarHelper {

    public static final int MAX_PILLAR_SCAN_HEIGHT = 48;

    private MolePillarHelper() {
    }

    /**
     * Pure check determining whether a target at {@code (targetX, targetY, targetZ)} stands
     * over/on a pillar at {@code columnPos} whose top solid block is {@code topBlockY}.
     */
    public static boolean isTargetOnPillarColumn(
            BlockPos columnPos,
            int topBlockY,
            double targetX,
            double targetY,
            double targetZ
    ) {
        double dx = Math.abs(targetX - (columnPos.getX() + 0.5));
        double dz = Math.abs(targetZ - (columnPos.getZ() + 0.5));
        return dx <= 1.15
                && dz <= 1.15
                && targetY >= topBlockY + 0.5
                && targetY <= topBlockY + 3.5;
    }

    /**
     * Returns {@code true} if all four horizontal neighbors at {@code pos} lack solid collision
     * (meaning {@code pos} is not horizontally braced by a wall, bridge, or wider platform).
     */
    public static boolean hasNoHorizontalSupport(ServerLevel level, BlockPos pos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = pos.relative(dir);
            if (!level.isLoaded(neighbor)) {
                return false;
            }
            if (!level.getBlockState(neighbor).getCollisionShape(level, neighbor).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns {@code true} if at least {@code minHeight} solid contiguous blocks starting at {@code basePos}
     * have zero horizontal support on all sides (used so Moles do not mistake trees/pillars for cliff walls).
     */
    public static boolean isIsolatedColumn(ServerLevel level, BlockPos basePos, int minHeight) {
        int height = 0;
        for (int dy = 0; dy < Math.max(1, minHeight) + 2; dy++) {
            BlockPos check = basePos.above(dy);
            if (!level.isLoaded(check)) {
                break;
            }
            BlockState state = level.getBlockState(check);
            if (state.isAir() || state.getCollisionShape(level, check).isEmpty()) {
                break;
            }
            if (!hasNoHorizontalSupport(level, check)) {
                return false;
            }
            height++;
        }
        return height >= minHeight;
    }

    /**
     * Checks whether {@code combatTarget} is supported by an isolated {@code 1x1} vertical pillar reaching down
     * near {@code referenceY} (handles sneaking near the block edge cleanly via {@code getOnPos}).
     */
    public static boolean isTargetStandingOnIsolatedPillar(
            ServerLevel level,
            int referenceY,
            @Nullable LivingEntity combatTarget
    ) {
        if (combatTarget == null || combatTarget.getY() < referenceY + 2.0) {
            return false;
        }
        BlockPos supportPos = combatTarget.onGround()
                ? combatTarget.getOnPos()
                : BlockPos.containing(combatTarget.getX(), combatTarget.getY() - 0.5, combatTarget.getZ());
        if (supportPos.getY() <= referenceY || !hasNoHorizontalSupport(level, supportPos)) {
            return false;
        }
        BlockPos atFeet = new BlockPos(supportPos.getX(), referenceY, supportPos.getZ());
        return isIsolated1x1PillarAhead(level, atFeet, combatTarget)
                || isIsolated1x1PillarAhead(level, atFeet.above(), combatTarget);
    }

    /**
     * Checks if {@code pillarBlockPos} is a breakable block supporting an isolated {@code 1x1} column
     * directly beneath {@code combatTarget}.
     */
    public static boolean isIsolated1x1PillarAhead(
            ServerLevel level,
            BlockPos pillarBlockPos,
            @Nullable LivingEntity combatTarget
    ) {
        if (combatTarget == null || !level.isLoaded(pillarBlockPos)) {
            return false;
        }
        BlockState baseState = level.getBlockState(pillarBlockPos);
        if (baseState.isAir()
                || baseState.getCollisionShape(level, pillarBlockPos).isEmpty()
                || baseState.getDestroySpeed(level, pillarBlockPos) < 0.0f) {
            return false;
        }
        return !collectIsolatedPillarAbove(level, pillarBlockPos, combatTarget).isEmpty();
    }

    /**
     * Collects every movable block in an isolated {@code 1x1} vertical column directly above {@code brokenPos}
     * when {@code combatTarget} stands on top of it. Returns an empty list if any neighbor provides side support,
     * an unbreakable block exists in the column, or {@code combatTarget} is not supported by this column.
     */
    public static List<BlockPos> collectIsolatedPillarAbove(
            ServerLevel level,
            BlockPos brokenPos,
            @Nullable LivingEntity combatTarget
    ) {
        if (combatTarget == null
                || combatTarget.getY() <= brokenPos.getY() + 1.0
                || Math.abs(combatTarget.getX() - (brokenPos.getX() + 0.5)) > 1.15
                || Math.abs(combatTarget.getZ() - (brokenPos.getZ() + 0.5)) > 1.15) {
            return List.of();
        }

        List<BlockPos> column = new ArrayList<>();
        for (int dy = 1; dy <= MAX_PILLAR_SCAN_HEIGHT; dy++) {
            BlockPos check = brokenPos.above(dy);
            if (!level.isLoaded(check)) {
                return List.of();
            }
            BlockState state = level.getBlockState(check);
            if (state.isAir() || state.getCollisionShape(level, check).isEmpty()) {
                break;
            }
            // Any unbreakable block stops settling immediately
            if (state.getDestroySpeed(level, check) < 0.0f) {
                return List.of();
            }
            if (!hasNoHorizontalSupport(level, check)) {
                return List.of();
            }
            column.add(check);
        }

        if (column.isEmpty()) {
            return List.of();
        }

        BlockPos topBlock = column.get(column.size() - 1);
        if (!isTargetOnPillarColumn(brokenPos, topBlock.getY(), combatTarget.getX(), combatTarget.getY(), combatTarget.getZ())) {
            return List.of();
        }
        return column;
    }

    /**
     * Returns {@code true} if {@code footPos} is passable air or fluid directly beneath an
     * isolated {@code 1x1} pillar supporting {@code combatTarget}, so stepping into {@code footPos}
     * would block downward column settling with the Mole's own bounding box.
     */
    public static boolean wouldStepUnderFloatingPillar(
            ServerLevel level,
            BlockPos footPos,
            @Nullable LivingEntity combatTarget
    ) {
        if (combatTarget == null || !level.isLoaded(footPos)) {
            return false;
        }
        if (!level.getBlockState(footPos).getCollisionShape(level, footPos).isEmpty()) {
            return false;
        }
        return !collectIsolatedPillarAbove(level, footPos, combatTarget).isEmpty();
    }

    /**
     * Shifts every block of an isolated {@code 1x1} pillar above {@code brokenPos} down by 1 block
     * (without spawning FallingBlockEntities), preserving block-entity payloads and ignoring unbreakables.
     */
    public static boolean trySettleIsolatedPillarAbove(
            ServerLevel level,
            BlockPos brokenPos,
            @Nullable LivingEntity combatTarget
    ) {
        List<BlockPos> column = collectIsolatedPillarAbove(level, brokenPos, combatTarget);
        if (column.isEmpty()) {
            return false;
        }
        // Avoid shifting a solid block down into a space currently occupied by a mob or player
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(brokenPos)).isEmpty()) {
            return false;
        }

        for (BlockPos srcPos : column) {
            BlockPos dstPos = srcPos.below();
            BlockState moveState = level.getBlockState(srcPos);
            BlockEntity oldBe = level.getBlockEntity(srcPos);
            CompoundTag beTag = oldBe != null ? oldBe.saveWithoutMetadata() : null;
            if (oldBe != null) {
                level.removeBlockEntity(srcPos);
            }
            level.setBlock(srcPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(dstPos, moveState, Block.UPDATE_ALL);
            if (beTag != null) {
                BlockEntity movedBe = level.getBlockEntity(dstPos);
                if (movedBe != null) {
                    movedBe.load(beTag);
                    movedBe.setChanged();
                }
            }
        }

        BlockState bottomMoved = level.getBlockState(brokenPos);
        if (!bottomMoved.isAir()
                && MoleSharedBreakPool.hasPlayerWithin(
                        level, brokenPos, MoleSharedBreakPool.MINING_FEEDBACK_PLAYER_RANGE_SQR)) {
            SoundType sound = bottomMoved.getSoundType();
            level.playSound(null, brokenPos, sound.getPlaceSound(), SoundSource.BLOCKS, 0.7f, 0.9f);
        }
        return true;
    }
}
