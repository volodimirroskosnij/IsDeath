package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Voracious ultra-fast eating AI goal for the Fat Sheep ("Жирич"):
 * activates ONLY when edible items or blocks are available (within bite reach or search radius) so
 * lower-priority wandering goals immediately take over on barren dirt patches (for example right after
 * shearing a max-size sheep down to a mobile size).
 */
public final class FatSheepEatGoal extends Goal {

    public static final int BITE_COOLDOWN_TICKS = 6;
    private static final int IDLE_SCAN_COOLDOWN_TICKS = 6;
    private static final double SEEK_SPEED_MODIFIER = 1.25;

    private final Sheep sheep;
    private int biteCooldown;
    private int idleScanCooldown;
    @Nullable
    private BlockPos soughtBlockPos;
    @Nullable
    private ItemEntity soughtItem;

    public FatSheepEatGoal(Sheep sheep) {
        this.sheep = sheep;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!this.sheep.isAlive()
                || !FatSheepController.isMobFatSheep(this.sheep)
                || !(this.sheep.level() instanceof ServerLevel level)
                || !(this.sheep instanceof IsDeathMobData data)) {
            return false;
        }
        if (this.idleScanCooldown > 0) {
            this.idleScanCooldown--;
            return false;
        }

        int eatCount = FatSheepController.getEatCount(data.isdeath$getModuleState());
        boolean immobile = FatSheepGrowthMath.isImmobile(eatCount);
        double scanRadius = immobile
                ? FatSheepGrowthMath.computeEatReachBlocks(eatCount)
                : FatSheepGrowthMath.computeSearchRadiusBlocks(eatCount);

        this.soughtItem = findNearestEdibleItem(level, scanRadius);
        if (this.soughtItem != null) {
            return true;
        }
        this.soughtBlockPos = findBestEdibleBlock(level, scanRadius, immobile);
        if (this.soughtBlockPos != null) {
            return true;
        }

        // No food in radius -> release MOVE/LOOK flags so RandomStrollGoal walks out of bald dirt!
        this.idleScanCooldown = IDLE_SCAN_COOLDOWN_TICKS;
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        if (!this.sheep.isAlive()
                || !FatSheepController.isMobFatSheep(this.sheep)
                || !(this.sheep.level() instanceof ServerLevel level)
                || !(this.sheep instanceof IsDeathMobData data)) {
            return false;
        }
        int eatCount = FatSheepController.getEatCount(data.isdeath$getModuleState());
        boolean immobile = FatSheepGrowthMath.isImmobile(eatCount);
        double maxDist = immobile
                ? FatSheepGrowthMath.computeEatReachBlocks(eatCount)
                : FatSheepGrowthMath.computeSearchRadiusBlocks(eatCount) + 1.5;

        if (this.soughtItem != null
                && this.soughtItem.isAlive()
                && FatSheepFoodHelper.isEdibleItem(this.soughtItem.getItem())
                && horizontalDistSq(this.soughtItem.getX(), this.soughtItem.getZ()) <= maxDist * maxDist) {
            return true;
        }
        this.soughtItem = null;

        if (this.soughtBlockPos != null
                && level.isLoaded(this.soughtBlockPos)
                && FatSheepFoodHelper.classifyBlock(level.getBlockState(this.soughtBlockPos))
                != FatSheepFoodHelper.BlockFoodKind.NONE
                && horizontalDistSq(this.soughtBlockPos.getX() + 0.5, this.soughtBlockPos.getZ() + 0.5)
                <= maxDist * maxDist) {
            return true;
        }
        this.soughtBlockPos = null;
        return false;
    }

    @Override
    public void stop() {
        this.soughtItem = null;
        this.soughtBlockPos = null;
    }

    @Override
    public void tick() {
        if (!(this.sheep.level() instanceof ServerLevel level) || !(this.sheep instanceof IsDeathMobData data)) {
            return;
        }

        CompoundTag state = data.isdeath$getModuleState();
        int eatCount = FatSheepController.getEatCount(state);
        boolean immobile = FatSheepGrowthMath.isImmobile(eatCount);
        double reach = FatSheepGrowthMath.computeEatReachBlocks(eatCount);

        if (this.biteCooldown > 0) {
            this.biteCooldown--;
        }

        // 1. Fast bite check on anything within mouth/perimeter reach (works even while immobile!)
        if (this.biteCooldown <= 0) {
            if (tryEatNearbyItem(level, state, reach) || tryEatNearbyBlock(level, state, reach)) {
                this.biteCooldown = BITE_COOLDOWN_TICKS;
                // Immediately re-acquire next nearby target without releasing goal if more buffet food exists
                double nextRadius = immobile ? reach : FatSheepGrowthMath.computeSearchRadiusBlocks(eatCount);
                this.soughtItem = findNearestEdibleItem(level, nextRadius);
                this.soughtBlockPos = this.soughtItem == null
                        ? findBestEdibleBlock(level, nextRadius, immobile)
                        : null;
                return;
            }
        }

        if (immobile) {
            return;
        }

        // 2. Navigate eagerly toward the active food target (with MoveControl fallback for giant 2..5-wide bodies!)
        if (this.soughtItem != null && this.soughtItem.isAlive()) {
            this.sheep.getLookControl().setLookAt(this.soughtItem, 30.0f, 30.0f);
            if (this.sheep.getBbWidth() <= 1.8f) {
                this.sheep.getNavigation().moveTo(this.soughtItem, SEEK_SPEED_MODIFIER);
                if (!this.sheep.getNavigation().isInProgress()) {
                    this.sheep.getMoveControl().setWantedPosition(
                            this.soughtItem.getX(), this.soughtItem.getY(), this.soughtItem.getZ(),
                            SEEK_SPEED_MODIFIER);
                }
            } else {
                this.sheep.getMoveControl().setWantedPosition(
                        this.soughtItem.getX(), this.soughtItem.getY(), this.soughtItem.getZ(),
                        SEEK_SPEED_MODIFIER);
            }
        } else if (this.soughtBlockPos != null) {
            double tx = this.soughtBlockPos.getX() + 0.5;
            double ty = this.soughtBlockPos.getY() + 0.5;
            double tz = this.soughtBlockPos.getZ() + 0.5;
            this.sheep.getLookControl().setLookAt(tx, ty, tz, 30.0f, 30.0f);
            if (this.sheep.getBbWidth() <= 1.8f) {
                if (this.sheep.getNavigation().isDone() || this.sheep.tickCount % 8 == 0) {
                    this.sheep.getNavigation().moveTo(tx, ty, tz, SEEK_SPEED_MODIFIER);
                }
                if (!this.sheep.getNavigation().isInProgress()) {
                    this.sheep.getMoveControl().setWantedPosition(tx, ty, tz, SEEK_SPEED_MODIFIER);
                }
            } else {
                this.sheep.getMoveControl().setWantedPosition(tx, ty, tz, SEEK_SPEED_MODIFIER);
            }
        }
    }

    private double horizontalDistSq(double x, double z) {
        double dx = x - this.sheep.getX();
        double dz = z - this.sheep.getZ();
        return dx * dx + dz * dz;
    }

    private boolean tryEatNearbyItem(ServerLevel level, CompoundTag state, double reach) {
        ItemEntity itemEntity = findNearestEdibleItem(level, reach);
        if (itemEntity == null) {
            return false;
        }
        ItemStack stack = itemEntity.getItem();
        double healthGain = FatSheepFoodHelper.getItemHealthGain(stack);
        ItemStack fxCopy = stack.copyWithCount(1);
        Vec3 pos = itemEntity.position();
        this.sheep.getLookControl().setLookAt(pos.x, pos.y, pos.z, 35.0f, 35.0f);

        stack.shrink(1);
        if (stack.isEmpty()) {
            itemEntity.discard();
        } else {
            itemEntity.setItem(stack);
        }

        FatSheepController.onMealConsumed(this.sheep, state, healthGain, pos, null, fxCopy);
        return true;
    }

    private boolean tryEatNearbyBlock(ServerLevel level, CompoundTag state, double reach) {
        BlockPos best = findBestEdibleBlock(level, reach, true);
        if (best == null) {
            return false;
        }
        BlockState blockState = level.getBlockState(best);
        FatSheepFoodHelper.BlockFoodKind kind = FatSheepFoodHelper.classifyBlock(blockState);
        if (kind == FatSheepFoodHelper.BlockFoodKind.NONE) {
            return false;
        }

        Vec3 center = Vec3.atCenterOf(best);
        this.sheep.getLookControl().setLookAt(center.x, center.y, center.z, 35.0f, 35.0f);

        if (kind == FatSheepFoodHelper.BlockFoodKind.TURF_TO_DIRT) {
            level.setBlock(best, Blocks.DIRT.defaultBlockState(), 3);
        } else {
            removeEatenBlockCleanly(level, best, blockState);
        }

        FatSheepController.onMealConsumed(this.sheep, state, kind.getHealthGain(), center, blockState, null);
        return true;
    }

    private static void removeEatenBlockCleanly(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof DoublePlantBlock
                && state.hasProperty(DoublePlantBlock.HALF)) {
            DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
            BlockPos other = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 35);
            if (level.isLoaded(other) && level.getBlockState(other).getBlock() instanceof DoublePlantBlock) {
                level.setBlock(other, Blocks.AIR.defaultBlockState(), 35);
            }
            return;
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    @Nullable
    private ItemEntity findNearestEdibleItem(ServerLevel level, double radius) {
        AABB searchBox = this.sheep.getBoundingBox().inflate(radius, 2.0, radius);
        List<ItemEntity> items = level.getEntitiesOfClass(
                ItemEntity.class,
                searchBox,
                e -> e.isAlive() && FatSheepFoodHelper.isEdibleItem(e.getItem())
        );
        ItemEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (ItemEntity candidate : items) {
            double distSq = horizontalDistSq(candidate.getX(), candidate.getZ());
            if (distSq <= radius * radius && distSq < bestDistSq) {
                bestDistSq = distSq;
                best = candidate;
            }
        }
        return best;
    }

    @Nullable
    private BlockPos findBestEdibleBlock(ServerLevel level, double radius, boolean immediateBite) {
        int r = Math.max(1, Mth.ceil(radius));
        int minY = Mth.floor(this.sheep.getY() - 1.1);
        int maxY = Mth.floor(this.sheep.getY() + this.sheep.getBbHeight() + (immediateBite ? 0.85 : 1.5));
        int baseX = Mth.floor(this.sheep.getX());
        int baseZ = Mth.floor(this.sheep.getZ());
        double maxDistSq = radius * radius;

        BlockPos bestPos = null;
        int bestPriority = -1;
        double bestDistSq = Double.MAX_VALUE;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = maxY; dy >= minY; dy--) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    cursor.set(baseX + dx, dy, baseZ + dz);
                    double distSq = horizontalDistSq(cursor.getX() + 0.5, cursor.getZ() + 0.5);
                    if (distSq > maxDistSq) {
                        continue;
                    }
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState blockState = level.getBlockState(cursor);
                    FatSheepFoodHelper.BlockFoodKind kind = FatSheepFoodHelper.classifyBlock(blockState);
                    if (kind == FatSheepFoodHelper.BlockFoodKind.NONE) {
                        continue;
                    }
                    int prio = kind.getPriority();
                    if (blockState.is(Blocks.FARMLAND)) {
                        prio = 2;
                    }
                    if (prio > bestPriority || (prio == bestPriority && distSq < bestDistSq)) {
                        bestPriority = prio;
                        bestDistSq = distSq;
                        bestPos = cursor.immutable();
                    }
                }
            }
        }
        return bestPos;
    }
}
