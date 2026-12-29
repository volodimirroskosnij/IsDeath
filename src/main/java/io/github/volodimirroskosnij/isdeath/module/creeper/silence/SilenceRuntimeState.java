package io.github.volodimirroskosnij.isdeath.module.creeper.silence;

/**
 * Compact per-entity runtime state attached directly to {@code IsDeathMobData.runtimeData}
 * with zero global registries or per-tick allocations.
 */
final class SilenceRuntimeState {

    boolean detonated;
    boolean initialScanDone;
    int nextScanTick;
    int repathCooldown;
    int failedRepathBackoff;
    double lastTargetX;
    double lastTargetY;
    double lastTargetZ;
    boolean hasLastTargetPos;
}
