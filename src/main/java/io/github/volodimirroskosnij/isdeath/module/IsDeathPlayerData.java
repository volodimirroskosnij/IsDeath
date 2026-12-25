package io.github.volodimirroskosnij.isdeath.module;

/**
 * Mixin-backed persistence accessor for per-player no-module ("none") chance.
 */
public interface IsDeathPlayerData {

    int isdeath$getNonePercent();

    void isdeath$setNonePercent(int percent);

    void isdeath$resetNonePercent();

    void isdeath$incrementNonePercent();
}
