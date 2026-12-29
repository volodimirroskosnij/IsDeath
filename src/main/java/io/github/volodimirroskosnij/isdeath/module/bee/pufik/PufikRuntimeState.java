package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Per-entity transient tick cache, wild flock state, live side-chest container holder,
 * and active viewer tracker for {@link PufikBeeModule}.
 */
final class PufikRuntimeState {

    long nextFlockScanTick = -1L;
    List<Bee> cachedFlockMates = List.of();

    long nextTinyThreatScanTick = -1L;
    boolean hasTinyThreatInDetectRadius;
    boolean hasTinyThreatInSafeRadius;
    Vec3 cachedFleeDirection = Vec3.ZERO;

    boolean flockStateLoaded;
    boolean meadowRest;
    @Nullable
    BlockPos meadowPos;
    int meadowRestTicks;
    int meadowCooldownTicks;
    double migrationDirX;
    double migrationDirZ;

    @Nullable
    PufikCargoHelper.PufikCargoContainer leftCargoContainer;
    @Nullable
    PufikCargoHelper.PufikCargoContainer rightCargoContainer;
    final Set<UUID> leftOpenViewerIds = new HashSet<>(2);
    final Set<UUID> rightOpenViewerIds = new HashSet<>(2);
    boolean hasRecallChunk;
    long lastRecallChunkLong;
    boolean transferringDimension;

    PufikRuntimeState() {
    }
}
