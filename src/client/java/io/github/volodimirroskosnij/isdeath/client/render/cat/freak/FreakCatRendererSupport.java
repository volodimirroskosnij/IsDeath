package io.github.volodimirroskosnij.isdeath.client.render.cat.freak;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Pure client-side helper for {@link FreakCatGeoRenderer}, mapping all 5 sequential cutscene phases
 * ({@code rise -> approach -> flip -> rip -> return_normal}) to GeckoLib animation names.
 */
public final class FreakCatRendererSupport {

    public static final ResourceLocation MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/freak_cat.geo.json");
    public static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/freak_cat.animation.json");
    public static final ResourceLocation DEFAULT_TEXTURE =
            new ResourceLocation("minecraft", "textures/entity/cat/white.png");

    public static final String ANIM_RISE = "animation.freak_cat.rise";
    public static final String ANIM_APPROACH = "animation.freak_cat.approach";
    public static final String ANIM_FLIP = "animation.freak_cat.flip";
    public static final String ANIM_RIP = "animation.freak_cat.rip";
    public static final String ANIM_RETURN_NORMAL = "animation.freak_cat.return_normal";

    public static final float MAX_HEAD_YAW_DEG = 30.0f;
    public static final float MAX_HEAD_PITCH_DEG = 25.0f;

    private FreakCatRendererSupport() {
    }

    public static String resolveAnimationForPhase(FreakCatPhase phase) {
        return switch (phase) {
            case RISING -> ANIM_RISE;
            case APPROACHING -> ANIM_APPROACH;
            case FLIPPING -> ANIM_FLIP;
            case RIPPING -> ANIM_RIP;
            case RETURNING, DISGUISED -> ANIM_RETURN_NORMAL;
        };
    }

    public static float clampHeadYaw(float rawYawDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawYawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadPitch(float rawPitchDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawPitchDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }
}
