package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Per-entity transient runtime cache attached via {@code IsDeathMobData} so {@link MagnetChickenController}
 * performs zero per-tick NBT reads and cleanly distinguishes head-mounting from genuine entity death.
 */
final class MagnetRuntimeState {

    @Nullable
    UUID pairId;
    MagnetPole pole = MagnetPole.RED;
    boolean pendingPartnerSpawn;
    boolean mountingToHead;
    boolean dyingFromPairLink;
    long lastTrackedTick = Long.MIN_VALUE;
    double lastTrackedX = Double.NaN;
    double lastTrackedY = Double.NaN;
    double lastTrackedZ = Double.NaN;
    byte lastSyncedFlags = (byte) 0xFF;
}
