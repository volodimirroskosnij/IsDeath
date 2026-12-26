package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * Per-mob transient runtime state for Mole ladder coordination, jump-notch gating, idle ores, and mining.
 */
final class MoleRuntimeState {

    long aliveTicks;
    boolean aliveTicksInitialized;
    int blocksBroken;
    boolean blocksBrokenInitialized;

    long ladderAssistUntilTick = -1L;
    long wanderObstructedUntilTick = -1L;
    @Nullable
    Direction wanderDirection;

    long allowCarvedJumpUntilTick = -1L;

    @Nullable
    BlockPos targetOrePos;
    final List<BlockPos> activeVeinBlocks = new ArrayList<>();
    final Long2LongOpenHashMap ignoredOresUntilTick = new Long2LongOpenHashMap();
    int activeVeinBlocksBroken;
    long nextOreSearchTick = -1L;
    long lastOreScanTick = -100L;
    double lastOreDistSqr = Double.MAX_VALUE;
    int oreStuckTicks;
    int oreNoProgressTicks;

    @Nullable
    Direction wallSeekDir;
    long wallSeekUntilTick = -1L;

    @Nullable
    Direction lockedTunnelDir;
    boolean activelyTunneling;
    boolean holdingPosition;

    long lastProgressTick;
    double lastProgressX;
    double lastProgressY;
    double lastProgressZ;
    boolean progressInitialized;

    @Nullable
    BlockPos activeBreakPos;
    int hitFeedbackCooldown;
    long miningVisualUntilTick = -1L;

    long nextPlayerScanTick = -1L;
    long nextMobScanTick = -1L;
    long nextMobRetargetTick = -1L;

    long nextPathProbeTick = -1L;
    int consecutiveFailedPathProbes;
    int lastTargetId = -1;

    @Nullable
    BlockPos cachedWallDistPos;
    @Nullable
    Direction cachedWallDistDir;
    int cachedWallDistRange;
    long cachedWallDistUntilTick = -1L;
    int cachedWallDist = -1;

    @Nullable
    BlockPos cachedNearbyWallPos;
    int cachedNearbyWallRange;
    long cachedNearbyWallUntilTick = -1L;
    @Nullable
    Direction cachedNearbyWallDir;
}
