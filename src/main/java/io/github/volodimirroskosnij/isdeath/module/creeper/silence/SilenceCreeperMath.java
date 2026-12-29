package io.github.volodimirroskosnij.isdeath.module.creeper.silence;

/**
 * Pure constants and stateless math for the {@code silence} Creeper module:
 * exact {@code 0.6 x 2.0} door-compatible hitbox, silent {@code 3.0f} explosion trigger,
 * adaptive LOD proximity scan intervals, and throttled pathfinding backoff.
 */
public final class SilenceCreeperMath {

    public static final float VANILLA_WIDTH = 0.6f;
    public static final float VANILLA_HEIGHT = 1.7f;
    public static final float TARGET_WIDTH = 0.6f;
    /**
     * Exact 2-block door-passable height ({@code 1.99f}, matching vanilla Skeleton/Villager) so
     * {@code NodeEvaluator}'s {@code Mth.floor(bbHeight + 1.0f)} evaluates to {@code 2} instead of {@code 3}
     * and allows smooth pathfinding through standard {@code 1 x 2} doorways and corridors.
     */
    public static final float TARGET_HEIGHT = 1.99f;

    public static final float WIDTH_SCALE = TARGET_WIDTH / VANILLA_WIDTH;
    public static final float HEIGHT_SCALE = TARGET_HEIGHT / VANILLA_HEIGHT;
    public static final float SHADOW_SCALE = 0.0f;

    public static final double MOVEMENT_SPEED = 0.25;
    public static final double CHASE_SPEED_MODIFIER = 1.0;
    public static final double FOLLOW_RANGE = 20.0;
    public static final double FOLLOW_RANGE_SQR = FOLLOW_RANGE * FOLLOW_RANGE;

    public static final float EXPLOSION_POWER = 3.0f;
    public static final double TRIGGER_RADIUS = 2.2;
    public static final double TRIGGER_RADIUS_SQR = TRIGGER_RADIUS * TRIGGER_RADIUS;

    public static final double LOD_NEAR_DIST_SQR = 64.0;
    public static final double LOD_MID_DIST_SQR = 576.0;
    public static final int LOD_NEAR_SCAN_INTERVAL = 1;
    public static final int LOD_MID_SCAN_INTERVAL = 3;
    public static final int LOD_FAR_SCAN_INTERVAL = 10;

    public static final double DIRECT_STEER_DIST_SQR = 9.0;
    public static final double REPATH_NEAR_DIST_SQR = 36.0;
    public static final double REPATH_MID_DIST_SQR = 144.0;
    public static final int REPATH_NEAR_INTERVAL = 4;
    public static final int REPATH_MID_INTERVAL = 10;
    public static final int REPATH_FAR_INTERVAL = 20;
    public static final int REPATH_FAILED_BACKOFF_INITIAL = 20;
    public static final int REPATH_FAILED_BACKOFF_MAX = 40;
    public static final double TARGET_MOVE_REPATH_THRESHOLD_SQR = 0.5625;

    private SilenceCreeperMath() {
    }

    /**
     * Returns {@code true} when a target player's center is within instant detonation distance
     * (works both in open space and through solid walls/floors/ceilings).
     */
    public static boolean isWithinDetonationRange(
            double creeperX,
            double creeperCenterY,
            double creeperZ,
            double playerX,
            double playerCenterY,
            double playerZ
    ) {
        double dx = playerX - creeperX;
        double dy = playerCenterY - creeperCenterY;
        double dz = playerZ - creeperZ;
        return dx * dx + dy * dy + dz * dz <= TRIGGER_RADIUS_SQR;
    }

    /**
     * Adaptive LOD player-scan interval in ticks based on squared distance to the nearest valid player.
     */
    public static int computeScanInterval(double nearestPlayerDistSqr) {
        if (nearestPlayerDistSqr <= LOD_NEAR_DIST_SQR) {
            return LOD_NEAR_SCAN_INTERVAL;
        }
        if (nearestPlayerDistSqr <= LOD_MID_DIST_SQR) {
            return LOD_MID_SCAN_INTERVAL;
        }
        return LOD_FAR_SCAN_INTERVAL;
    }

    /**
     * Computes staggered initial phase offset so simultaneously spawned creepers do not scan on the same tick.
     */
    public static int computeInitialStagger(int entityId, int interval) {
        if (interval <= 1) {
            return 1;
        }
        return 1 + Math.floorMod(entityId, interval);
    }

    /**
     * Dynamic A* pathfinding recalculation interval based on squared distance to the tracked player.
     */
    public static int computeRepathInterval(double targetDistSqr) {
        if (targetDistSqr <= REPATH_NEAR_DIST_SQR) {
            return REPATH_NEAR_INTERVAL;
        }
        if (targetDistSqr <= REPATH_MID_DIST_SQR) {
            return REPATH_MID_INTERVAL;
        }
        return REPATH_FAR_INTERVAL;
    }

    /**
     * Exponential backoff when navigation cannot reach a target (e.g., player on a pillar or across a chasm).
     */
    public static int nextFailedRepathBackoff(int currentBackoff) {
        if (currentBackoff <= 0) {
            return REPATH_FAILED_BACKOFF_INITIAL;
        }
        return Math.min(REPATH_FAILED_BACKOFF_MAX, currentBackoff * 2);
    }
}
