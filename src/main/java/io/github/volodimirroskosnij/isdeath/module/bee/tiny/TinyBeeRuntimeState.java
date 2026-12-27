package io.github.volodimirroskosnij.isdeath.module.bee.tiny;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Per-mob transient runtime cache for {@link TinyBeeModule} eliminating per-tick NBT reads,
 * repeated hive block lookups, and {@link BlockPos}/{@link UUID} allocations during hive ecology and combat.
 */
final class TinyBeeRuntimeState {

    boolean hivePosCached;
    @Nullable
    BlockPos boundHivePos;
    @Nullable
    UUID swarmId;
    boolean hiveIntactCached = true;
    long nextHiveCheckTick = -1L;
    boolean activeRegistered;
}
