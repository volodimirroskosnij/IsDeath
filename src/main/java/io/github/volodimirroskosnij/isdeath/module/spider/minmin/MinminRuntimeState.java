package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Per-entity transient runtime state cached on each {@code minmin} Cave Spider via {@code isdeath$runtimeData}.
 */
final class MinminRuntimeState {

    @Nullable
    UUID hordeId;
    int hordeTargetSize = MinminSpiderMath.MIN_HORDE_SIZE;
    boolean registered;
    boolean pendingHordeSpawn;

    @Nullable
    MinminHordeManager.HordeRecord hordeRef;

    /** Reusable scratch cursor eliminating per-tick {@link BlockPos} allocations on AI &amp; fluid checks. */
    final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

    boolean hasDesiredMove;
    double desiredMoveX;
    double desiredMoveY;
    double desiredMoveZ;
    boolean calmNestCrawling;
    long nextWebWanderTick = -1L;
    long webClimbingUntilTick = -1L;

    long nextTargetScanTick = -1L;
    long nextBiteTick = -1L;
    long biteAnimUntilTick = -1L;
    long breedAnimUntilTick = -1L;
    long nextPounceTick = -1L;
    long nextFluidEscapeTick = -1L;
    long nextPatrolRepathTick = -1L;

    void setDesiredMove(double x, double y, double z) {
        this.hasDesiredMove = true;
        this.desiredMoveX = x;
        this.desiredMoveY = y;
        this.desiredMoveZ = z;
    }

    void clearDesiredMove() {
        this.hasDesiredMove = false;
    }
}
