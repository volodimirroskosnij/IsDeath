package io.github.volodimirroskosnij.isdeath.module.cat.freak;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Pure deterministic math for {@link FreakCatModule}: action-flag bit-packing, trigger/flee ranges,
 * cutscene hitbox scaling, approach stride interpolation, upright hoist, sideways {@code 90°} flip,
 * ripping tension stretch, and split-in-half separation offsets.
 */
public final class FreakCatMath {

    public static final double TRIGGER_RANGE = 3.5;
    public static final double FLEE_STOP_RANGE = 4.2;
    public static final double FLEE_MAX_RANGE = 10.0;
    public static final int POST_SCENE_COOLDOWN_TICKS = 60;
    public static final double VANILLA_CAT_MAX_HEALTH = 10.0;

    public static final int APPROACH_RUN_TICKS = 12;
    public static final float APPROACH_GRAB_PROGRESS =
            (float) APPROACH_RUN_TICKS / (float) FreakCatPhase.APPROACHING.getDurationTicks();

    public static final int RIP_SNAP_TICK = 18;
    public static final int RIP_KILL_TICK = 28;
    public static final float RIP_SNAP_PROGRESS =
            (float) RIP_SNAP_TICK / (float) FreakCatPhase.RIPPING.getDurationTicks();

    public static final float CUTSCENE_WIDTH_SCALE = 1.20f;
    public static final float CUTSCENE_HEIGHT_SCALE = 2.70f;

    public static final double GRAB_STAND_DISTANCE = 1.15;
    public static final double GRAB_PAWS_FORWARD = 1.15;
    public static final double GRAB_PAWS_HEIGHT = 1.10;
    public static final float MAX_TENSION_STRETCH = 1.65f;
    public static final double SPLIT_BASE_OFFSET = 0.24;
    public static final double SPLIT_MAX_EXTRA_OFFSET = 0.72;

    private static final int PHASE_MASK = 0x07;
    private static final int PROGRESS_SHIFT = 3;
    private static final int PROGRESS_MAX = 31;

    private FreakCatMath() {
    }

    public static byte packActionFlags(FreakCatPhase phase, int phaseTick) {
        int id = phase.getId() & PHASE_MASK;
        int dur = phase.getDurationTicks();
        int quantized = 0;
        if (dur > 0) {
            float ratio = Mth.clamp((float) phaseTick / (float) Math.max(1, dur - 1), 0.0f, 1.0f);
            quantized = Mth.clamp(Math.round(ratio * PROGRESS_MAX), 0, PROGRESS_MAX);
        }
        return (byte) (id | (quantized << PROGRESS_SHIFT));
    }

    public static FreakCatPhase unpackPhase(byte flags) {
        return FreakCatPhase.byId(flags & PHASE_MASK);
    }

    public static float unpackProgress(byte flags) {
        int quantized = (flags & 0xFF) >>> PROGRESS_SHIFT;
        return Mth.clamp(quantized / (float) PROGRESS_MAX, 0.0f, 1.0f);
    }

    public static float computeWidthScale(FreakCatPhase phase) {
        return phase.isCutscene() ? CUTSCENE_WIDTH_SCALE : 1.0f;
    }

    public static float computeHeightScale(FreakCatPhase phase) {
        return phase.isCutscene() ? CUTSCENE_HEIGHT_SCALE : 1.0f;
    }

    public static float computeYawToTarget(double dx, double dz) {
        return (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
    }

    /**
     * Computes the horizontal stand position {@value #GRAB_STAND_DISTANCE} blocks in front of the
     * victim along the cat's approach line so the Freak Cat runs right up into paw-grab reach.
     */
    public static Vec3 computeGrabStandPosition(Vec3 catStartPos, Vec3 victimStartPos, float catYawDeg) {
        double rad = Math.toRadians(catYawDeg);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        return new Vec3(
                victimStartPos.x - fx * GRAB_STAND_DISTANCE,
                catStartPos.y,
                victimStartPos.z - fz * GRAB_STAND_DISTANCE
        );
    }

    /**
     * Interpolates the Freak Cat's position during {@link FreakCatPhase#APPROACHING}:
     * smoothly strides from {@code catStartPos} to {@code grabStandPos} over the first
     * {@value #APPROACH_RUN_TICKS} ticks, then plants its feet to hoist the victim.
     */
    public static Vec3 computeCatApproachPosition(Vec3 catStartPos, Vec3 grabStandPos, float progress) {
        float runT = smoothstep(Mth.clamp(progress / APPROACH_GRAB_PROGRESS, 0.0f, 1.0f));
        return new Vec3(
                Mth.lerp(runT, catStartPos.x, grabStandPos.x),
                Mth.lerp(runT, catStartPos.y, grabStandPos.y),
                Mth.lerp(runT, catStartPos.z, grabStandPos.z)
        );
    }

    /**
     * Computes the exact world-space pin position for a grabbed victim across every phase:
     * <ul>
     *   <li>{@code RISING} &amp; {@code APPROACHING} run sub-phase: stays frozen on the ground at {@code victimStartPos}.</li>
     *   <li>{@code APPROACHING} hoist sub-phase: smoothly lifts upright into outstretched paws.</li>
     *   <li>{@code FLIPPING} &amp; {@code RIPPING}: held cleanly at outstretched paw height.</li>
     * </ul>
     */
    public static Vec3 computeVictimPinPosition(
            Vec3 catPos,
            Vec3 victimStartPos,
            float catYawDeg,
            FreakCatPhase phase,
            float progress
    ) {
        double rad = Math.toRadians(catYawDeg);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        Vec3 pawsPos = new Vec3(
                catPos.x + fx * GRAB_PAWS_FORWARD,
                catPos.y + GRAB_PAWS_HEIGHT,
                catPos.z + fz * GRAB_PAWS_FORWARD
        );

        if (phase == FreakCatPhase.RISING) {
            return victimStartPos;
        }
        if (phase == FreakCatPhase.APPROACHING) {
            if (progress <= APPROACH_GRAB_PROGRESS) {
                return victimStartPos;
            }
            float hoistT = smoothstep(Mth.clamp(
                    (progress - APPROACH_GRAB_PROGRESS) / (1.0f - APPROACH_GRAB_PROGRESS), 0.0f, 1.0f));
            return new Vec3(
                    Mth.lerp(hoistT, victimStartPos.x, pawsPos.x),
                    Mth.lerp(hoistT, victimStartPos.y, pawsPos.y),
                    Mth.lerp(hoistT, victimStartPos.z, pawsPos.z)
            );
        }
        return pawsPos;
    }

    /**
     * Computes the victim's sideways roll angle in degrees:
     * strictly {@code 0°} (upright) during {@code RISING} and {@code APPROACHING},
     * smoothly flipping {@code 0° -> 90°} during {@code FLIPPING}, and locked completely
     * horizontal ({@code 90°}) during {@code RIPPING}.
     */
    public static float computeVictimSidewaysRollDeg(FreakCatPhase phase, float progress) {
        if (phase == FreakCatPhase.FLIPPING) {
            return 90.0f * smoothstep(Mth.clamp(progress, 0.0f, 1.0f));
        }
        if (phase == FreakCatPhase.RIPPING) {
            return 90.0f;
        }
        return 0.0f;
    }

    /**
     * Computes progressive body-length stretch during pre-snap ripping tension ({@code 1.0x -> 1.65x}).
     */
    public static float computeVictimTensionStretch(FreakCatPhase phase, float progress) {
        if (phase != FreakCatPhase.RIPPING) {
            return 1.0f;
        }
        if (progress >= RIP_SNAP_PROGRESS) {
            return 1.0f;
        }
        float tension = Mth.clamp(progress / RIP_SNAP_PROGRESS, 0.0f, 1.0f);
        return 1.0f + (MAX_TENSION_STRETCH - 1.0f) * tension * tension;
    }

    /**
     * Returns {@code true} once the Freak Cat reaches the snap frame where the sideways victim visually
     * splits into two halves flying apart into left and right paws.
     */
    public static boolean isSplitHalvesActive(FreakCatPhase phase, float progress) {
        return phase == FreakCatPhase.RIPPING && progress >= RIP_SNAP_PROGRESS;
    }

    /**
     * Computes lateral half-separation distance in world blocks after the rip snap frame.
     */
    public static double computeSplitHalfOffsetBlocks(float progress) {
        if (progress < RIP_SNAP_PROGRESS) {
            return 0.0;
        }
        float splitT = Mth.clamp((progress - RIP_SNAP_PROGRESS) / (1.0f - RIP_SNAP_PROGRESS), 0.0f, 1.0f);
        return SPLIT_BASE_OFFSET + SPLIT_MAX_EXTRA_OFFSET * smoothstep(splitT);
    }

    public static float smoothstep(float t) {
        float c = Mth.clamp(t, 0.0f, 1.0f);
        return c * c * (3.0f - 2.0f * c);
    }
}
