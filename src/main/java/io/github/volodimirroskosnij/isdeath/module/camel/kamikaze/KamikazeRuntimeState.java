package io.github.volodimirroskosnij.isdeath.module.camel.kamikaze;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Per-mob transient runtime state for {@link KamikazeModule}.
 */
final class KamikazeRuntimeState {

    enum Phase {
        SLEEPING,
        LEAPING
    }

    Phase phase = Phase.SLEEPING;
    int leapTicks;
    long nextScanTick = -1L;
    boolean detonated;
    boolean flatDash;
    int flatDashTicks;
    Vec3 flatCruiseVelocity = Vec3.ZERO;
    @Nullable
    UUID targetPlayerId;
}
