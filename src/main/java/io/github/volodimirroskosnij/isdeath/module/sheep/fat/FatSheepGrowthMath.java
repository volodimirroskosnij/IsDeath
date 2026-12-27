package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

/**
 * Pure deterministic growth, monotonic hitbox, seamless 3-stage morphing, progressive knockback resistance,
 * movement-speed, shearing, and starvation math for the Fat Sheep ("Жирич") across all 81 steps ({@code 0..80}).
 */
public final class FatSheepGrowthMath {

    public static final int MAX_MEALS = 80;
    public static final int STAGE_2_THRESHOLD = 25;
    public static final int STAGE_3_THRESHOLD = 60;

    public static final double BASE_MAX_HEALTH = 20.0;
    public static final double REGULAR_MEAL_HEALTH_GAIN = 1.0;
    public static final double HAY_MEAL_HEALTH_GAIN = 2.0;

    public static final double BASE_MOVEMENT_SPEED = 0.23;
    /**
     * Because Minecraft's {@code Entity.getInputVector} squares {@code speed < 1.0} ({@code speed * zza}),
     * an attribute value of {@code 0.10} equals {@code (0.10 / 0.23)^2 ≈ 19%} of vanilla sheep speed:
     * visibly slow and heavy at 79 meals while still genuinely able to crawl after shearing from 80.
     */
    public static final double MIN_MOBILE_SPEED = 0.10;
    public static final float FIRE_DAMAGE_MULTIPLIER = 4.0f;

    public static final float VANILLA_SHEEP_WIDTH = 0.9f;
    public static final float VANILLA_SHEEP_HEIGHT = 1.3f;
    public static final float MAX_HITBOX_WIDTH = 5.0f;
    public static final float MAX_HITBOX_HEIGHT = 3.5f;

    public static final float MIN_SHEAR_BREAK_CHANCE = 0.05f;
    public static final float MAX_SHEAR_BREAK_CHANCE = 0.60f;

    public static final int STARVATION_GRACE_TICKS = 400;
    public static final int STARVATION_DAMAGE_INTERVAL_TICKS = 20;
    public static final double STARVATION_MAX_HP_RATIO = 0.05;
    public static final float MIN_STARVATION_DAMAGE = 2.0f;

    private static final float STAGE_1_MAX_WIDTH = 1.38f;
    private static final float STAGE_2_MIN_WIDTH = 1.42f;
    private static final float STAGE_2_MAX_WIDTH = 3.20f;
    private static final float STAGE_3_MIN_WIDTH = 3.30f;

    private static final float STAGE_1_MAX_HEIGHT = 1.62f;
    private static final float STAGE_2_MIN_HEIGHT = 1.65f;
    private static final float STAGE_2_MAX_HEIGHT = 2.38f;
    private static final float STAGE_3_MIN_HEIGHT = 2.42f;

    private FatSheepGrowthMath() {
    }

    public static int clampEatCount(int eatCount) {
        if (eatCount <= 0) {
            return 0;
        }
        return Math.min(eatCount, MAX_MEALS);
    }

    /**
     * Resolves which 3D GeckoLib model stage to display:
     * <ul>
     *   <li>{@code 1}: {@code 0..24} (starting sheep gradually puffing up into Stage 2)</li>
     *   <li>{@code 2}: {@code 25..59} (chunky wool monolith widening &amp; sagging into Stage 3)</li>
     *   <li>{@code 3}: {@code 60..80} (collapsed mega-loaf growing cleanly up to 5x5 blocks)</li>
     * </ul>
     */
    public static int resolveStage(int eatCount) {
        int clamped = clampEatCount(eatCount);
        if (clamped >= STAGE_3_THRESHOLD) {
            return 3;
        }
        if (clamped >= STAGE_2_THRESHOLD) {
            return 2;
        }
        return 1;
    }

    public static boolean isImmobile(int eatCount) {
        return clampEatCount(eatCount) >= MAX_MEALS;
    }

    /**
     * Progress within the current stage in {@code [0.0, 1.0]}.
     */
    public static float computeStageProgress(int eatCount) {
        int clamped = clampEatCount(eatCount);
        if (clamped < STAGE_2_THRESHOLD) {
            return clamped / (float) (STAGE_2_THRESHOLD - 1);
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return (clamped - STAGE_2_THRESHOLD) / (float) (STAGE_3_THRESHOLD - 1 - STAGE_2_THRESHOLD);
        }
        return (clamped - STAGE_3_THRESHOLD) / (float) (MAX_MEALS - STAGE_3_THRESHOLD);
    }

    /**
     * Strictly monotonically increasing bounding-box width from {@code 0.90} blocks (0 meals)
     * up to exact {@code 5.00} blocks (80 meals, 5x5 cap) with zero jumps across stages.
     */
    public static float computeHitboxWidth(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return VANILLA_SHEEP_WIDTH + t * (STAGE_1_MAX_WIDTH - VANILLA_SHEEP_WIDTH);
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return STAGE_2_MIN_WIDTH + t * (STAGE_2_MAX_WIDTH - STAGE_2_MIN_WIDTH);
        }
        return STAGE_3_MIN_WIDTH + t * (MAX_HITBOX_WIDTH - STAGE_3_MIN_WIDTH);
    }

    /**
     * Strictly monotonically increasing bounding-box height from {@code 1.30} blocks (0 meals)
     * up to {@code 3.50} blocks (80 meals) — never drops when transitioning Stage 1 -> 2 -> 3.
     */
    public static float computeHitboxHeight(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return VANILLA_SHEEP_HEIGHT + t * (STAGE_1_MAX_HEIGHT - VANILLA_SHEEP_HEIGHT);
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return STAGE_2_MIN_HEIGHT + t * (STAGE_2_MAX_HEIGHT - STAGE_2_MIN_HEIGHT);
        }
        return STAGE_3_MIN_HEIGHT + t * (MAX_HITBOX_HEIGHT - STAGE_3_MIN_HEIGHT);
    }

    /**
     * Uniform entity pose scale keeping head &amp; legs well-proportioned across all 3 stages while
     * {@code wool_coat} per-bone morphing bridges Stage 1 -> Stage 2 -> Stage 3 seamlessly.
     */
    public static float computeRenderScale(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return 1.0f + t * 0.06f;
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return 1.03f + t * 0.43f;
        }
        return 1.32f + t * 0.68f;
    }

    public static float computeWoolCoatMorphScaleX(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return 1.0f + t * 0.68f;
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return 1.0f + t * 0.59f;
        }
        return 1.0f;
    }

    public static float computeWoolCoatMorphScaleY(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return 1.0f + t * 0.56f;
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return 1.0f + t * 0.04f;
        }
        return 1.0f;
    }

    public static float computeWoolCoatMorphScaleZ(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return 1.0f + t * 0.32f;
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return 1.0f + t * 0.24f;
        }
        return 1.0f;
    }

    /**
     * Gentle downward belly sag (in GeoLib pixel units) as wool bloats toward the next stage.
     */
    public static float computeWoolCoatSagOffsetY(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float t = computeStageProgress(clamped);
        if (clamped < STAGE_2_THRESHOLD) {
            return -1.8f * t;
        }
        if (clamped < STAGE_3_THRESHOLD) {
            return -3.6f * t;
        }
        return 0.0f;
    }

    public static float computeWidthScale(int eatCount) {
        return computeHitboxWidth(eatCount) / VANILLA_SHEEP_WIDTH;
    }

    public static float computeHeightScale(int eatCount) {
        return computeHitboxHeight(eatCount) / VANILLA_SHEEP_HEIGHT;
    }

    public static float computeShadowRadius(int eatCount) {
        return computeHitboxWidth(eatCount) * 0.52f;
    }

    /**
     * Smoothly decreases movement speed from {@code 0.23} (0 meals) down to a noticeable sluggish crawl
     * ({@code 0.035}) at 79 meals, and exact {@code 0.0} (immobile) at 80 meals — so shearing once from
     * max size immediately restores visible mobility.
     */
    public static double computeMovementSpeed(int eatCount) {
        int clamped = clampEatCount(eatCount);
        if (clamped >= MAX_MEALS) {
            return 0.0;
        }
        // Compensate for Minecraft's quadratic (speed^2) ground acceleration when speed < 1.0
        double minRatio = (MIN_MOBILE_SPEED * MIN_MOBILE_SPEED) / (BASE_MOVEMENT_SPEED * BASE_MOVEMENT_SPEED);
        double t = clamped / (double) (MAX_MEALS - 1);
        double realSpeedRatio = minRatio + (1.0 - minRatio) * (1.0 - t);
        return BASE_MOVEMENT_SPEED * Math.sqrt(realSpeedRatio);
    }

    /**
     * Progressive knockback resistance scaling linearly from {@code 0.0} (vanilla knockback at 0 meals)
     * up to {@code 1.0} (complete knockback immunity at full max size 80 meals).
     */
    public static double computeKnockbackResistance(int eatCount) {
        int clamped = clampEatCount(eatCount);
        return clamped / (double) MAX_MEALS;
    }

    /**
     * Probability {@code [0.05..0.60]} that shearing instantly breaks the player's shears.
     */
    public static float computeShearBreakChance(int eatCount) {
        int clamped = clampEatCount(eatCount);
        float progress = clamped / (float) MAX_MEALS;
        return MIN_SHEAR_BREAK_CHANCE + progress * (MAX_SHEAR_BREAK_CHANCE - MIN_SHEAR_BREAK_CHANCE);
    }

    /**
     * Reverses one meal's worth of bonus max health on shear, landing cleanly on {@link #BASE_MAX_HEALTH}
     * when shrunk all the way back to 0 meals.
     */
    public static double computeMaxHealthAfterShear(int previousEatCount, double currentMaxHealth) {
        if (previousEatCount <= 1 || currentMaxHealth <= BASE_MAX_HEALTH) {
            return BASE_MAX_HEALTH;
        }
        double bonus = Math.max(0.0, currentMaxHealth - BASE_MAX_HEALTH);
        double scaledBonus = bonus * ((double) (previousEatCount - 1) / (double) previousEatCount);
        double candidate = BASE_MAX_HEALTH + scaledBonus;
        double roundedHalfHp = Math.round(candidate * 2.0) / 2.0;
        return Math.max(BASE_MAX_HEALTH, roundedHalfHp);
    }

    public static double computeEatReachBlocks(int eatCount) {
        return (computeHitboxWidth(eatCount) * 0.5) + 1.35;
    }

    public static double computeSearchRadiusBlocks(int eatCount) {
        int clamped = clampEatCount(eatCount);
        if (clamped >= MAX_MEALS) {
            return computeEatReachBlocks(clamped);
        }
        double progress = clamped / (double) MAX_MEALS;
        return Math.max(7.0, 14.0 - 5.0 * progress);
    }

    public static float computeStarvationDamage(double maxHealth) {
        return (float) Math.max(MIN_STARVATION_DAMAGE, Math.ceil(maxHealth * STARVATION_MAX_HP_RATIO));
    }
}
