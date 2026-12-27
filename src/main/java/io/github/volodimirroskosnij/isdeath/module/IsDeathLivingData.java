package io.github.volodimirroskosnij.isdeath.module;

/**
 * Mixin-backed persistence accessor for living-entity state tracked by Is Death
 * (such as permanent Totem prohibition after harming a Sacred Cow).
 */
public interface IsDeathLivingData {

    boolean isdeath$isTotemBanned();

    void isdeath$setTotemBanned(boolean banned);
}
