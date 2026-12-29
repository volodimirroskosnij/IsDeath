package io.github.volodimirroskosnij.isdeath.module.cat.freak;

import java.util.UUID;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Per-entity transient server runtime state for {@link FreakCatModule}.
 */
final class FreakCatRuntimeState {

    FreakCatPhase phase = FreakCatPhase.DISGUISED;
    int phaseTicks;
    int cooldownTicks;
    float lockedYaw;
    @Nullable
    Vec3 anchorPos;
    @Nullable
    Vec3 catStartPos;
    @Nullable
    Vec3 grabStandPos;
    @Nullable
    Vec3 victimStartPos;
    @Nullable
    LivingEntity victim;
    @Nullable
    UUID victimUuid;
    boolean victimPrevNoGravity;
    boolean victimPrevNoAi;
    boolean snapFxPlayed;
    boolean killExecuted;
    boolean revengeDeathTriggered;
    boolean dieAfterCutscene;
    @Nullable
    DamageSource pendingDeathSource;

    FreakCatRuntimeState() {
    }
}
