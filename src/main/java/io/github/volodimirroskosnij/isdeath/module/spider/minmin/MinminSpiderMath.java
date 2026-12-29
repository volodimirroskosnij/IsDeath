package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Pure deterministic constants, horde sizing, bite reach, poison duration, and action-flag math
 * for the {@code minmin} Cave Spider module.
 */
public final class MinminSpiderMath {

    /** Exact x0.10 scale applied to Cave Spider (0.7 x 0.5 -> exact 0.07 x 0.05 block hitbox). */
    public static final float SCALE = 0.10f;

    /** Vanilla CaveSpiderRenderer scale (0.7f) multiplied by x0.10 = 0.07f model scale. */
    public static final float GEO_RENDER_SCALE = 0.07f;

    /** 0.5 HP (0.25 hearts): dies in a single hit from any damage source. */
    public static final double MAX_HEALTH = 0.5;

    /** Direct melee bite damage (0.1 HP, zero knockback, zero invulnerability ticks). */
    public static final float BITE_DAMAGE = 0.1f;

    /** Brisk yet controllable micro-spider movement speed (just above vanilla 0.30). */
    public static final double MOVEMENT_SPEED = 0.34;

    /** Minimum client render distance (blocks) so x0.10 hitbox does not cull at 4 blocks. */
    public static final double MIN_RENDER_DISTANCE = 48.0;

    /** Follow range attribute covering aggro + active cobweb seeking. */
    public static final double FOLLOW_RANGE = 28.0;

    /** Always-aggressive enemy acquisition radius (blocks). */
    public static final double AGGRO_RADIUS = 10.0;
    public static final double AGGRO_RADIUS_SQR = AGGRO_RADIUS * AGGRO_RADIUS;

    /** Basic Poison I applied on every 0-damage bite (4 seconds = 80 ticks). */
    public static final int POISON_DURATION_TICKS = 80;
    public static final int POISON_AMPLIFIER = 0;

    /**
     * Prevents swarm bite spam from resetting Poison duration back to 80 before the 25-tick cadence
     * hits 75/50/25 (vanilla lockout bug): only refresh duration once it counts down to &lt;= 55 ticks.
     */
    public static final int POISON_REFRESH_THRESHOLD_TICKS = 55;

    /** Slight grace above 80 ticks so the final poison tick at t=75..80 remains lethal cleanly. */
    public static final int LETHAL_POISON_GRACE_TICKS = 85;

    /** Maximum horizontal edge-to-edge padding for strictly point-blank ("full in-contact") bites. */
    public static final double POINT_BLANK_REACH_PADDING = 0.20;

    /** Maximum true vertical bounding-box gap for point-blank bites (allows grass paths/slabs, blocks 1-block ledges). */
    public static final double MAX_VERTICAL_BITE_GAP = 0.38;

    /** Shared horde enemy scan radius around centroid (covers 10-block aggro + horde spread). */
    public static final double HORDE_ENEMY_SCAN_RADIUS = AGGRO_RADIUS + 8.0;

    /** Bite cooldown per individual minmin spider (ticks). */
    public static final int BITE_COOLDOWN_TICKS = 14;
    public static final int BITE_ANIM_TICKS = 7;

    /** Horde size bounds (inclusive): each horde rolls its fixed target cap in [5..30]. */
    public static final int MIN_HORDE_SIZE = 5;
    public static final int MAX_HORDE_SIZE = 30;

    /** Active cobweb nest search radius (blocks), strict nest tether (10 blocks), and auto-hatch rate (4s). */
    public static final int COBWEB_SEARCH_RADIUS = 24;
    public static final int COBWEB_SEARCH_VERTICAL_DOWN = 8;
    public static final int COBWEB_SEARCH_VERTICAL_UP = 12;
    public static final double NEST_TETHER_RADIUS = 10.0;
    public static final double NEST_TETHER_RADIUS_SQR = NEST_TETHER_RADIUS * NEST_TETHER_RADIUS;
    public static final double NEST_RETURN_TRIGGER_SQR = 9.2 * 9.2;
    public static final double NEST_PATROL_MAX_RADIUS = 8.0;
    public static final long COBWEB_CACHE_TTL_TICKS = 40L;
    public static final long COBWEB_REPLENISH_INTERVAL_TICKS = 80L;
    public static final double COBWEB_BREED_TOUCH_RADIUS = 1.35;
    public static final double COBWEB_BREED_TOUCH_RADIUS_SQR =
            COBWEB_BREED_TOUCH_RADIUS * COBWEB_BREED_TOUCH_RADIUS;

    /** Horde cohesion and wandering parameters. */
    public static final double HORDE_REGROUP_DIST = 6.5;
    public static final double HORDE_REGROUP_DIST_SQR = HORDE_REGROUP_DIST * HORDE_REGROUP_DIST;
    public static final double HORDE_FOLLOW_STOP_DIST_SQR = 4.0;
    public static final double PLAYER_BREED_ACTIVE_RADIUS = 64.0;
    public static final double PLAYER_BREED_ACTIVE_RADIUS_SQR =
            PLAYER_BREED_ACTIVE_RADIUS * PLAYER_BREED_ACTIVE_RADIUS;

    /** Pounce jump bounds (blocks) and upward velocity. */
    public static final double POUNCE_MIN_DIST_SQR = 2.25;
    public static final double POUNCE_MAX_DIST_SQR = 16.0;
    public static final double POUNCE_VERTICAL_VELOCITY = 0.30;
    public static final double POUNCE_HORIZONTAL_IMPULSE = 0.32;

    /** Synced {@code isdeath$actionFlags} bitmasks for client GeckoLib animations. */
    public static final byte ACTION_FLAG_BITING = 1 << 0;
    public static final byte ACTION_FLAG_BREEDING = 1 << 1;
    public static final byte ACTION_FLAG_CLIMBING = 1 << 2;

    private MinminSpiderMath() {
    }

    public static int clampHordeSize(int size) {
        return Mth.clamp(size, MIN_HORDE_SIZE, MAX_HORDE_SIZE);
    }

    public static int rollHordeSize(RandomSource random) {
        return MIN_HORDE_SIZE + random.nextInt(MAX_HORDE_SIZE - MIN_HORDE_SIZE + 1);
    }

    public static boolean canReplenishHorde(int aliveCount, int targetSize) {
        int clampedTarget = clampHordeSize(targetSize);
        return aliveCount > 0 && aliveCount < clampedTarget;
    }

    public static boolean isWithinAggroRange(double distSqr) {
        return distSqr >= 0.0 && distSqr <= AGGRO_RADIUS_SQR;
    }

    /**
     * Returns {@code true} when {@code (x, y, z)} lies strictly within {@value #NEST_TETHER_RADIUS}
     * blocks of the cobweb nest center {@code (nestX + 0.5, nestY + 0.5, nestZ + 0.5)}.
     */
    public static boolean isWithinNestTether(
            double x, double y, double z, int nestX, int nestY, int nestZ
    ) {
        double dx = x - (nestX + 0.5);
        double dy = y - (nestY + 0.5);
        double dz = z - (nestZ + 0.5);
        return (dx * dx + dy * dy + dz * dz) <= NEST_TETHER_RADIUS_SQR;
    }

    /**
     * Computes strictly point-blank horizontal bite reach squared: the tiny 0.07-wide spider must
     * press right against the target's hitbox edge ({@value #POINT_BLANK_REACH_PADDING} block pad).
     */
    public static double computeBiteReachSqr(float attackerWidth, float targetWidth) {
        double reach = (attackerWidth * 0.5) + (targetWidth * 0.5) + POINT_BLANK_REACH_PADDING;
        return reach * reach;
    }

    /**
     * Computes true vertical gap between two bounding boxes' {@code [minY, maxY]} spans.
     * Returns {@code 0.0} when they vertically overlap; prevents floor-level micro-spiders from
     * biting enemies standing high above them on ledges.
     */
    public static double computeVerticalGap(double minA, double maxA, double minB, double maxB) {
        if (maxA < minB) {
            return minB - maxA;
        }
        if (maxB < minA) {
            return minA - maxB;
        }
        return 0.0;
    }

    /**
     * Computes crowd-balanced target score for each individual spider so a horde fans out across
     * all nearby enemies (each spider attacking its own nearest under-saturated foe) instead of
     * piling all 30 spiders onto a single target. Lower score wins.
     */
    public static double computeSpreadTargetScore(double distance, int otherAttackersOnTarget, int idealPerTarget) {
        int cap = Math.max(1, idealPerTarget);
        double penalty = otherAttackersOnTarget * 0.85;
        if (otherAttackersOnTarget >= cap) {
            penalty += (otherAttackersOnTarget - cap + 1) * 3.5;
        }
        return distance + penalty;
    }

    public static byte packActionFlags(boolean biting, boolean breeding, boolean climbing) {
        int flags = 0;
        if (biting) {
            flags |= ACTION_FLAG_BITING;
        }
        if (breeding) {
            flags |= ACTION_FLAG_BREEDING;
        }
        if (climbing) {
            flags |= ACTION_FLAG_CLIMBING;
        }
        return (byte) flags;
    }
}
