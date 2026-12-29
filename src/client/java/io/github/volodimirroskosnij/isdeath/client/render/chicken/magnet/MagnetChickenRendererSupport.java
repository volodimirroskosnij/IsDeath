package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Shared client resource locations, safe head-angle clamping, and animated golden enchantment
 * glint {@link RenderType} helpers for {@code magnet} Chicken renderers.
 */
public final class MagnetChickenRendererSupport {

    public static final ResourceLocation MODEL_RED =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/magnet_chicken_red.geo.json");
    public static final ResourceLocation MODEL_BLUE =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/magnet_chicken_blue.geo.json");
    public static final ResourceLocation MODEL_HEAD_RED =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/magnet_chicken_head_red.geo.json");
    public static final ResourceLocation MODEL_HEAD_BLUE =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/magnet_chicken_head_blue.geo.json");
    public static final ResourceLocation ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/magnet_chicken.animation.json");
    public static final ResourceLocation TEXTURE_RED =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/chicken/magnet_chicken_red.png");
    public static final ResourceLocation TEXTURE_BLUE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/chicken/magnet_chicken_blue.png");
    public static final ResourceLocation GOLDEN_GLINT_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/misc/magnet_golden_glint.png");
    public static final ResourceLocation WORLDS_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/gui/magnet_worlds.png");

    public static final float MAX_HEAD_YAW_DEG = 50.0f;
    public static final float MAX_HEAD_PITCH_DEG = 35.0f;

    private MagnetChickenRendererSupport() {
    }

    public static ResourceLocation getWorldModel(MagnetPole pole) {
        return pole == MagnetPole.BLUE ? MODEL_BLUE : MODEL_RED;
    }

    public static ResourceLocation getHeadModel(MagnetPole pole) {
        return pole == MagnetPole.BLUE ? MODEL_HEAD_BLUE : MODEL_HEAD_RED;
    }

    public static ResourceLocation getTexture(MagnetPole pole) {
        return pole == MagnetPole.BLUE ? TEXTURE_BLUE : TEXTURE_RED;
    }

    public static float clampHeadYaw(float rawDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadPitch(float rawDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }

    /**
     * Returns an additive scrolling golden glint {@link RenderType} (vanilla {@code energySwirl}
     * pipeline — 100% compatible with Sodium, Indium, ImmediatelyFast, and macOS OpenGL Core Profile).
     */
    public static RenderType createGoldenGlintRenderType(float ageInTicks) {
        float u = (ageInTicks * 0.015f) % 1.0f;
        float v = (ageInTicks * 0.008f) % 1.0f;
        return RenderType.energySwirl(GOLDEN_GLINT_TEXTURE, u, v);
    }
}
