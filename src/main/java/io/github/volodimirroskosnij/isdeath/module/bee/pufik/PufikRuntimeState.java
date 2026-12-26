package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import java.util.List;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.phys.Vec3;

/**
 * Per-entity transient tick cache for {@link PufikBeeModule} that eliminates repeated
 * per-tick entity-section scans across flock AI, Tiny Bee flee AI, and staying checks.
 */
final class PufikRuntimeState {

    long nextFlockScanTick = -1L;
    List<Bee> cachedFlockMates = List.of();

    long nextTinyThreatScanTick = -1L;
    boolean hasTinyThreatInDetectRadius;
    boolean hasTinyThreatInSafeRadius;
    Vec3 cachedFleeDirection = Vec3.ZERO;

    PufikRuntimeState() {
    }
}
