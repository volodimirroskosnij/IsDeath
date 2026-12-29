package io.github.volodimirroskosnij.isdeath.client.render.spider.minmin;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderMath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Pure client-side helper for {@link MinminSpiderGeoRenderer}: resource paths, animation resolvers,
 * and safe absolute head-angle clamping.
 */
public final class MinminSpiderRendererSupport {

    public static final ResourceLocation MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/minmin_spider.geo.json");
    public static final ResourceLocation TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/spider/minmin_spider.png");
    public static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/spider/minmin_spider_glowmask.png");
    public static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/minmin_spider.animation.json");

    public static final String ANIM_IDLE = "animation.minmin_spider.idle";
    public static final String ANIM_SKITTER = "animation.minmin_spider.skitter";
    public static final String ANIM_CLIMB = "animation.minmin_spider.climb";
    public static final String ANIM_BITE = "animation.minmin_spider.bite";
    public static final String ANIM_BREED_PULSE = "animation.minmin_spider.breed_pulse";

    public static final float MAX_HEAD_YAW_DEG = 35.0f;
    public static final float MAX_HEAD_PITCH_DEG = 25.0f;

    private MinminSpiderRendererSupport() {
    }

    public static String resolveLocomotionAnimation(boolean climbing, boolean moving) {
        if (climbing) {
            return ANIM_CLIMB;
        }
        return moving ? ANIM_SKITTER : ANIM_IDLE;
    }

    public static boolean isBitingFlags(byte actionFlags) {
        return (actionFlags & MinminSpiderMath.ACTION_FLAG_BITING) != 0;
    }

    public static boolean isBreedingFlags(byte actionFlags) {
        return (actionFlags & MinminSpiderMath.ACTION_FLAG_BREEDING) != 0;
    }

    public static boolean isClimbingFlags(byte actionFlags) {
        return (actionFlags & MinminSpiderMath.ACTION_FLAG_CLIMBING) != 0;
    }

    public static float clampHeadYaw(float rawYawDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawYawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadPitch(float rawPitchDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawPitchDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }
}
