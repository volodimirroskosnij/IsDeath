package io.github.volodimirroskosnij.isdeath.client.render.cat.freak;

import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatMath;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import org.jetbrains.annotations.Nullable;

/**
 * Pure camera-roll math for a player grabbed by {@link FreakCatModule}:
 * keeps the player's horizon upright during {@code RISING}/{@code APPROACHING}, smoothly rolls
 * their camera {@code 0° -> 90°} sideways during {@code FLIPPING}, and locks their view sideways
 * at {@code 90°} (with a subtle pre-snap tension shudder) during {@code RIPPING}.
 */
public final class FreakCatCameraHelper {

    private static final float MAX_TENSION_SHUDDER_DEG = 2.5f;

    private FreakCatCameraHelper() {
    }

    /**
     * Resolves the current camera roll in degrees for {@code cameraEntity} on the client,
     * returning {@code 0.0f} whenever the camera entity is not actively held in a Freak Cat cutscene.
     */
    public static float resolveCameraRollDeg(@Nullable Entity cameraEntity, float partialTick) {
        if (!(cameraEntity instanceof LivingEntity living)) {
            return 0.0f;
        }
        Cat grabber = FreakCatVictimTracker.getClientGrabber(living);
        if (grabber == null) {
            return 0.0f;
        }
        FreakCatPhase phase = FreakCatModule.getSyncedPhase(grabber);
        if (!phase.isCutscene() || phase == FreakCatPhase.RETURNING) {
            return 0.0f;
        }
        float baseProgress = FreakCatModule.getSyncedPhaseProgress(grabber);
        float smoothProgress = computeSmoothPhaseProgress(phase, baseProgress, partialTick);
        return computeCameraRollDeg(phase, smoothProgress);
    }

    /**
     * Interpolates the quantized synced phase progress smoothly across render sub-ticks.
     */
    public static float computeSmoothPhaseProgress(
            FreakCatPhase phase,
            float syncedProgress,
            float partialTick
    ) {
        int duration = phase.getDurationTicks();
        if (duration <= 1) {
            return Mth.clamp(syncedProgress, 0.0f, 1.0f);
        }
        float tickStep = Mth.clamp(partialTick, 0.0f, 1.0f) / (float) (duration - 1);
        return Mth.clamp(syncedProgress + tickStep, 0.0f, 1.0f);
    }

    /**
     * Computes camera roll angle in degrees matching the victim's sideways flip ({@code 0° -> 90°}).
     */
    public static float computeCameraRollDeg(FreakCatPhase phase, float progress) {
        float baseRoll = FreakCatMath.computeVictimSidewaysRollDeg(phase, progress);
        if (phase == FreakCatPhase.RIPPING && progress < FreakCatMath.RIP_SNAP_PROGRESS) {
            float tension = Mth.clamp(progress / FreakCatMath.RIP_SNAP_PROGRESS, 0.0f, 1.0f);
            float shudder = Mth.sin(progress * 42.0f) * MAX_TENSION_SHUDDER_DEG * tension;
            return baseRoll + shudder;
        }
        return baseRoll;
    }
}
