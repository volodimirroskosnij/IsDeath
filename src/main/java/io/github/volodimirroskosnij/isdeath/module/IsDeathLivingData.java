package io.github.volodimirroskosnij.isdeath.module;

/**
 * Mixin-backed persistence accessor for living-entity state tracked by Is Death
 * (such as permanent Totem prohibition after harming a Sacred Cow and lethal {@code minmin} poison).
 */
public interface IsDeathLivingData {

    boolean isdeath$isTotemBanned();

    void isdeath$setTotemBanned(boolean banned);

    default boolean isdeath$hasLethalPoison() {
        return false;
    }

    default void isdeath$setLethalPoisonTicks(int ticks) {
    }
}
