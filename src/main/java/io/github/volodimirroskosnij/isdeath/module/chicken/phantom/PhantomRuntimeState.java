package io.github.volodimirroskosnij.isdeath.module.chicken.phantom;

/**
 * Lightweight transient runtime state for a single live {@code phantom} Chicken.
 */
final class PhantomRuntimeState {

    boolean initialScanDone;
    long nextPeriodicScanTick = -1L;
    long lastScanTick = -1L;
    double lastScanX;
    double lastScanY;
    double lastScanZ;
}
