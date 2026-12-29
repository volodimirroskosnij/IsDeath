package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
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
    private static final int DISTANT_BITE_COOLDOWN_TICKS = 32;
    private static final double ACTIVE_PLAYER_PROXIMITY_RADIUS = 40.0;
    private static final int IDLE_SCAN_COOLDOWN_TICKS = 15;
    private static final int ITEM_SCAN_INTERVAL_TICKS = 12;
    private static final double LOCAL_REACQUIRE_MARGIN = 2.5;
    private static final double SEEK_SPEED_MODIFIER = 1.25;

    private final Sheep sheep;
    private int biteCooldown;
    private int idleScanCooldown;
    private int itemScanCooldown;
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
        if (level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            this.soughtBlockPos = findBestEdibleBlock(level, scanRadius, immobile);
            if (this.soughtBlockPos != null) {
                return true;
            }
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
                && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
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
        int eatCount = FatSheepController.getSyncedEatCount(this.sheep);
        boolean immobile = FatSheepGrowthMath.isImmobile(eatCount);
        double reach = FatSheepGrowthMath.computeEatReachBlocks(eatCount);

        if (this.biteCooldown > 0) {
            this.biteCooldown--;
        }
        if (this.itemScanCooldown > 0) {
            this.itemScanCooldown--;
        }

        // 1. Fast bite check on anything within mouth/perimeter reach (works even while immobile!)
        if (this.biteCooldown <= 0) {
            boolean ate = tryEatNearbyItem(level, state, reach) || tryEatNearbyBlock(level, state, reach);
            if (ate) {
                boolean nearPlayer = level.players().isEmpty()
                        || level.hasNearbyAlivePlayer(
                                this.sheep.getX(), this.sheep.getY(), this.sheep.getZ(),
                                ACTIVE_PLAYER_PROXIMITY_RADIUS);
                this.biteCooldown = nearPlayer ? BITE_COOLDOWN_TICKS : DISTANT_BITE_COOLDOWN_TICKS;
                // Prefer cheap local re-acquire around mouth/perimeter before falling back to full radius
                double nextRadius = immobile ? reach : FatSheepGrowthMath.computeSearchRadiusBlocks(eatCount);
                reacquireNextTargetAfterBite(level, reach, nextRadius, immobile);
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
        ItemEntity itemEntity = null;
        if (this.soughtItem != null
                && this.soughtItem.isAlive()
                && FatSheepFoodHelper.isEdibleItem(this.soughtItem.getItem())
                && horizontalDistSq(this.soughtItem.getX(), this.soughtItem.getZ()) <= reach * reach) {
            itemEntity = this.soughtItem;
        } else if (this.itemScanCooldown <= 0) {
            this.itemScanCooldown = ITEM_SCAN_INTERVAL_TICKS;
            itemEntity = findNearestEdibleItem(level, reach);
        }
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
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            this.soughtBlockPos = null;
            return false;
        }
        BlockPos best = null;
        if (this.soughtBlockPos != null
                && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && level.isLoaded(this.soughtBlockPos)
                && horizontalDistSq(this.soughtBlockPos.getX() + 0.5, this.soughtBlockPos.getZ() + 0.5)
                <= reach * reach
                && FatSheepFoodHelper.isEdibleBlock(level.getBlockState(this.soughtBlockPos))) {
            best = this.soughtBlockPos;
        } else {
            best = findBestEdibleBlock(level, reach, true);
        }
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
            level.setBlock(best, Blocks.DIRT.defaultBlockState(), 2);
        } else {
            removeEatenBlockCleanly(level, best, blockState);
        }

        if (best.equals(this.soughtBlockPos)) {
            this.soughtBlockPos = null;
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

    private void reacquireNextTargetAfterBite(
            ServerLevel level,
            double reach,
            double fullRadius,
            boolean immobile
    ) {
        double localRadius = immobile ? reach : Math.min(fullRadius, reach + LOCAL_REACQUIRE_MARGIN);
        if (this.soughtItem != null && !this.soughtItem.isAlive()) {
            this.soughtItem = null;
        }
        if (this.soughtItem != null) {
            this.soughtBlockPos = null;
            return;
        }

        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            this.soughtBlockPos = null;
            return;
        }

        // Keep an already-chosen target if it survived the bite and remains within range
        if (this.soughtBlockPos != null
                && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && level.isLoaded(this.soughtBlockPos)
                && FatSheepFoodHelper.isEdibleBlock(level.getBlockState(this.soughtBlockPos))
                && horizontalDistSq(this.soughtBlockPos.getX() + 0.5, this.soughtBlockPos.getZ() + 0.5)
                <= fullRadius * fullRadius) {
            return;
        }

        this.soughtBlockPos = findBestEdibleBlock(level, localRadius, immobile);
        if (this.soughtBlockPos != null || immobile || fullRadius <= localRadius) {
            return;
        }

        // Local patch exhausted -> fall back to full search radius
        this.soughtBlockPos = findBestEdibleBlock(level, fullRadius, false);
        if (this.soughtBlockPos == null && this.itemScanCooldown <= 0) {
            this.itemScanCooldown = ITEM_SCAN_INTERVAL_TICKS;
            this.soughtItem = findNearestEdibleItem(level, fullRadius);
        }
    }

    @Nullable
    private BlockPos findBestEdibleBlock(ServerLevel level, double radius, boolean immediateBite) {
        int r = Math.max(1, Mth.ceil(radius));
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(this.sheep.getY() - 1.1));
        int maxY = Math.min(
                level.getMaxBuildHeight() - 1,
                Mth.floor(this.sheep.getY() + this.sheep.getBbHeight() + (immediateBite ? 0.85 : 1.5))
        );
        if (minY > maxY) {
            return null;
        }

        int baseX = Mth.floor(this.sheep.getX());
        int baseZ = Mth.floor(this.sheep.getZ());
        int minChunkX = SectionPos.blockToSectionCoord(baseX - r);
        int maxChunkX = SectionPos.blockToSectionCoord(baseX + r);
        int minChunkZ = SectionPos.blockToSectionCoord(baseZ - r);
        int maxChunkZ = SectionPos.blockToSectionCoord(baseZ + r);
        int minSecY = SectionPos.blockToSectionCoord(minY);
        int maxSecY = SectionPos.blockToSectionCoord(maxY);

        int spanChunkX = maxChunkX - minChunkX + 1;
        int spanChunkZ = maxChunkZ - minChunkZ + 1;
        int spanSecY = maxSecY - minSecY + 1;
        LevelChunkSection[] edibleSections = new LevelChunkSection[spanChunkX * spanChunkZ * spanSecY];
        boolean[] colHasEdible = new boolean[spanChunkX * spanChunkZ];
        boolean anyEdibleSection = false;
        int maxPossiblePriority = 1;

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            int cxOff = cx - minChunkX;
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                int czOff = cz - minChunkZ;
                int colIdx = cxOff * spanChunkZ + czOff;
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = minSecY; sy <= maxSecY; sy++) {
                    int secIdx = chunk.getSectionIndexFromSectionY(sy);
                    if (secIdx < 0 || secIdx >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[secIdx];
                    if (section == null || section.hasOnlyAir()
                            || !section.maybeHas(FatSheepFoodHelper::isEdibleBlock)) {
                        continue;
                    }
                    edibleSections[(colIdx * spanSecY) + (sy - minSecY)] = section;
                    colHasEdible[colIdx] = true;
                    anyEdibleSection = true;
                    if (maxPossiblePriority < 4
                            && section.maybeHas(s -> FatSheepFoodHelper.isBlockPriorityAtLeast(s, 4))) {
                        maxPossiblePriority = 4;
                    } else if (maxPossiblePriority < 3
                            && section.maybeHas(s -> FatSheepFoodHelper.isBlockPriorityAtLeast(s, 3))) {
                        maxPossiblePriority = 3;
                    } else if (maxPossiblePriority < 2
                            && section.maybeHas(s -> FatSheepFoodHelper.isBlockPriorityAtLeast(s, 2))) {
                        maxPossiblePriority = 2;
                    }
                }
            }
        }
        if (!anyEdibleSection) {
            return null;
        }

        double maxDistSq = radius * radius;
        boolean hasBest = false;
        int bestX = 0;
        int bestY = 0;
        int bestZ = 0;
        int bestPriority = -1;
        double bestDistSq = Double.MAX_VALUE;

        for (int ring = 0; ring <= r; ring++) {
            if (hasBest && bestPriority >= maxPossiblePriority) {
                double minRingDist = Math.max(0.0, ring - 0.5);
                if (minRingDist * minRingDist > bestDistSq) {
                    break;
                }
            }
            for (int dx = -ring; dx <= ring; dx++) {
                boolean onEdgeX = Math.abs(dx) == ring;
                int wx = baseX + dx;
                int cxOff = SectionPos.blockToSectionCoord(wx) - minChunkX;
                int localX = wx & 15;
                int dzStep = onEdgeX || ring == 0 ? 1 : (ring * 2);
                for (int dz = -ring; dz <= ring; dz += dzStep) {
                    int wz = baseZ + dz;
                    double distSq = horizontalDistSq(wx + 0.5, wz + 0.5);
                    if (distSq > maxDistSq) {
                        continue;
                    }
                    if (bestPriority >= maxPossiblePriority && distSq >= bestDistSq) {
                        continue;
                    }
                    int czOff = SectionPos.blockToSectionCoord(wz) - minChunkZ;
                    int colIdx = cxOff * spanChunkZ + czOff;
                    if (!colHasEdible[colIdx]) {
                        continue;
                    }
                    int colBase = colIdx * spanSecY;
                    int localZ = wz & 15;
                    for (int dy = maxY; dy >= minY; dy--) {
                        int syOff = SectionPos.blockToSectionCoord(dy) - minSecY;
                        LevelChunkSection section = edibleSections[colBase + syOff];
                        if (section == null) {
                            continue;
                        }
                        BlockState blockState = section.getBlockState(localX, dy & 15, localZ);
                        FatSheepFoodHelper.BlockFoodKind kind = FatSheepFoodHelper.classifyBlock(blockState);
                        if (kind == FatSheepFoodHelper.BlockFoodKind.NONE) {
                            continue;
                        }
                        int prio = FatSheepFoodHelper.getEffectiveBlockPriority(blockState, kind);
                        if (prio > bestPriority || (prio == bestPriority && distSq < bestDistSq)) {
                            bestPriority = prio;
                            bestDistSq = distSq;
                            bestX = wx;
                            bestY = dy;
                            bestZ = wz;
                            hasBest = true;
                        }
                    }
                }
            }
        }
        return hasBest ? new BlockPos(bestX, bestY, bestZ) : null;
    }
}
