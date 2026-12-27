package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

/**
 * Pure deterministic constants, sync-encoding, spawn-roll math, and escort formation geometry
 * for the {@code sektant} Cow module (Sacred Cow + 10 poor village Guardian Cow variants).
 */
public final class SektantCowMath {

    /** Exact 1% chance inside {@code sektant} module to spawn as the Sacred Cow (99% Guardian). */
    public static final int SACRED_SPAWN_CHANCE_PERCENT = 1;
    public static final int ROLL_DENOMINATOR = 100;

    /** Number of distinct poor village Guardian Cow visual skins (0..9). */
    public static final int GUARDIAN_VARIANT_COUNT = 10;

    /** Synced {@code isdeath$moduleInt} sentinel representing the Sacred Cow (Guardians use 0..9). */
    public static final int SYNC_ROLE_SACRED = 100;

    /** Synced {@code isdeath$actionFlags} bitmasks. */
    public static final byte ACTION_FLAG_ACTIVE_MOVE = 1;
    public static final byte ACTION_FLAG_HEADBUTT = 2;

    /** Sacred Cow Totem Blessing aura radius (blocks). */
    public static final double TOTEM_AURA_RADIUS = 10.0;
    public static final double TOTEM_AURA_RADIUS_SQR = TOTEM_AURA_RADIUS * TOTEM_AURA_RADIUS;
    public static final int TOTEM_AURA_SCAN_INTERVAL_TICKS = 5;

    /** Sacred Cow flee behavior parameters. */
    public static final float SACRED_FLEE_RANGE = 16.0f;
    public static final double SACRED_FLEE_WALK_SPEED = 1.15;
    public static final double SACRED_FLEE_SPRINT_SPEED = 1.40;

    /** Guardian Cow vanilla-parity stats and 0.5-heart headbutt attack parameters. */
    public static final double GUARDIAN_MAX_HEALTH = 10.0;
    public static final double GUARDIAN_MOVEMENT_SPEED = 0.20;
    public static final float GUARDIAN_ATTACK_DAMAGE = 1.0f;
    public static final int GUARDIAN_ATTACK_COOLDOWN_TICKS = 20;
    public static final int GUARDIAN_HEADBUTT_ANIM_TICKS = 8;
    public static final double GUARDIAN_ATTACK_REACH_SQR = 6.25;

    /** Guardian Cow search, escort, attack, and conversion radii (blocks). */
    public static final double GUARDIAN_SEARCH_RADIUS = 96.0;
    public static final double GUARDIAN_ESCORT_RADIUS = 18.0;
    public static final double GUARDIAN_ESCORT_LEASH_RADIUS = 22.0;
    public static final double GUARDIAN_ESCORT_LEASH_RADIUS_SQR =
            GUARDIAN_ESCORT_LEASH_RADIUS * GUARDIAN_ESCORT_LEASH_RADIUS;
    public static final double GUARDIAN_ATTACK_SCAN_RADIUS = 16.0;
    public static final double GUARDIAN_CONVERSION_SEEK_RADIUS = 12.0;
    public static final double GUARDIAN_CONVERSION_SEEK_RADIUS_SQR =
            GUARDIAN_CONVERSION_SEEK_RADIUS * GUARDIAN_CONVERSION_SEEK_RADIUS;
    public static final double GUARDIAN_CONVERSION_REACH = 3.5;
    public static final double GUARDIAN_CONVERSION_REACH_SQR = GUARDIAN_CONVERSION_REACH * GUARDIAN_CONVERSION_REACH;
    public static final int GUARDIAN_CONVERSION_INTERVAL_TICKS = 20;

    private static final double ESCORT_RING_MIN_RADIUS = 3.2;
    private static final double ESCORT_RING_MAX_RADIUS = 5.2;
    private static final double ESCORT_ORBIT_RAD_PER_TICK = 0.012;
    private static final double TWO_PI_OVER_TWELVE = (Math.PI * 2.0) / 12.0;

    private SektantCowMath() {
    }

    /**
     * Returns {@code true} iff {@code roll0To99} falls in the 1% Sacred Cow window ({@code 0}).
     */
    public static boolean isSacredRoll(int roll0To99) {
        return Math.floorMod(roll0To99, ROLL_DENOMINATOR) < SACRED_SPAWN_CHANCE_PERCENT;
    }

    /**
     * Wraps any integer variant index cleanly into {@code [0, 9]}.
     */
    public static int clampVariant(int rawVariant) {
        return Math.floorMod(rawVariant, GUARDIAN_VARIANT_COUNT);
    }

    /**
     * Encodes role and village variant into a single synced integer for {@code isdeath$moduleInt}.
     */
    public static int encodeSyncState(boolean sacred, int variant) {
        return sacred ? SYNC_ROLE_SACRED : clampVariant(variant);
    }

    /**
     * Decodes whether the synced {@code isdeath$moduleInt} represents the Sacred Cow.
     */
    public static boolean isSyncedSacred(int syncValue) {
        return syncValue == SYNC_ROLE_SACRED;
    }

    /**
     * Decodes the Guardian village variant {@code [0, 9]} from {@code isdeath$moduleInt}.
     */
    public static int decodeSyncedVariant(int syncValue) {
        if (syncValue == SYNC_ROLE_SACRED) {
            return 0;
        }
        return clampVariant(syncValue);
    }

    private static double computeEscortAngle(int guardianEntityId, long gameTime) {
        int slot = Math.floorMod(guardianEntityId, 12);
        return (slot * TWO_PI_OVER_TWELVE) + (gameTime * ESCORT_ORBIT_RAD_PER_TICK);
    }

    private static double computeEscortRadius(int guardianEntityId) {
        int slot = Math.floorMod(guardianEntityId, 12);
        double radiusT = (slot % 3) * 0.5;
        return ESCORT_RING_MIN_RADIUS + (ESCORT_RING_MAX_RADIUS - ESCORT_RING_MIN_RADIUS) * radiusT;
    }

    /**
     * Zero-allocation X offset of the orbiting escort slot around the Sacred Cow.
     */
    public static double computeEscortRingOffsetX(int guardianEntityId, long gameTime) {
        return Math.cos(computeEscortAngle(guardianEntityId, gameTime)) * computeEscortRadius(guardianEntityId);
    }

    /**
     * Zero-allocation Z offset of the orbiting escort slot around the Sacred Cow.
     */
    public static double computeEscortRingOffsetZ(int guardianEntityId, long gameTime) {
        return Math.sin(computeEscortAngle(guardianEntityId, gameTime)) * computeEscortRadius(guardianEntityId);
    }

    /**
     * Computes a gently orbiting escort ring offset {@code [dx, dz]} around the Sacred Cow so a crowd
     * of Guardians naturally surrounds her from all directions instead of stacking on one point.
     */
    public static double[] computeEscortRingOffset(int guardianEntityId, long gameTime) {
        double angle = computeEscortAngle(guardianEntityId, gameTime);
        double radius = computeEscortRadius(guardianEntityId);
        return new double[]{Math.cos(angle) * radius, Math.sin(angle) * radius};
    }
}
