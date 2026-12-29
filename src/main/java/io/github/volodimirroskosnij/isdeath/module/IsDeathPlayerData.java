package io.github.volodimirroskosnij.isdeath.module;

import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadSnapshot;
import org.jetbrains.annotations.Nullable;

/**
 * Mixin-backed persistence accessor for per-player no-module ("none") chance
 * and head-perched {@code magnet} Chicken state.
 */
public interface IsDeathPlayerData {

    int isdeath$getNonePercent();

    void isdeath$setNonePercent(int percent);

    void isdeath$resetNonePercent();

    void isdeath$incrementNonePercent();

    @Nullable
    MagnetHeadSnapshot isdeath$getHeadMagnet();

    void isdeath$setHeadMagnet(@Nullable MagnetHeadSnapshot snapshot);

    @Nullable
    MagnetHeadSnapshot isdeath$getPendingRespawnMagnet();

    void isdeath$setPendingRespawnMagnet(@Nullable MagnetHeadSnapshot snapshot);
}
