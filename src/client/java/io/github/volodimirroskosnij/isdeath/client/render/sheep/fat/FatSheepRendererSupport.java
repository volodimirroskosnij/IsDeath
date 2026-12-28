package io.github.volodimirroskosnij.isdeath.client.render.sheep.fat;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;

/**
 * Pure client-side helper for Fat Sheep ("Жирич") animations, head angle clamping, and 16-color +
 * {@code jeb_} rainbow wool tinting.
 */
public final class FatSheepRendererSupport {

    public static final String ANIM_IDLE = "animation.fat_sheep.idle";
    public static final String ANIM_WALK = "animation.fat_sheep.walk";
    public static final String ANIM_IMMOBILE = "animation.fat_sheep.immobile";
    public static final String ANIM_STARVE = "animation.fat_sheep.starve";
    public static final String ANIM_HEAD_IDLE = "animation.fat_sheep.head_idle";
    public static final String ANIM_EAT = "animation.fat_sheep.eat";

    public static final String BONE_WOOL_COAT = "wool_coat";
    public static final String BONE_HEAD_WOOL = "head_wool";
    public static final String[] LEG_WOOL_BONES = {
            "leg_wool_rf", "leg_wool_lf", "leg_wool_rh", "leg_wool_lh"
    };

    public static final float MAX_HEAD_YAW_DEG = 55.0f;
    public static final float STAGE_3_MAX_HEAD_YAW_DEG = 35.0f;
    public static final float MAX_HEAD_PITCH_DEG = 35.0f;
    public static final float WALK_SWING_THRESHOLD = 0.04f;

    public enum LocomotionState {
        IDLE,
        WALK,
        IMMOBILE,
        STARVE
    }

    private FatSheepRendererSupport() {
    }

    public static LocomotionState resolveLocomotion(
            boolean immobile,
            boolean starving,
            boolean isMoving,
            float limbSwingAmount
    ) {
        if (starving) {
            return LocomotionState.STARVE;
        }
        if (immobile) {
            return LocomotionState.IMMOBILE;
        }
        if (isMoving || limbSwingAmount > WALK_SWING_THRESHOLD) {
            return LocomotionState.WALK;
        }
        return LocomotionState.IDLE;
    }

    public static boolean isWoolTintBone(@Nullable String boneName) {
        if (boneName == null) {
            return false;
        }
        return BONE_WOOL_COAT.equals(boneName)
                || BONE_HEAD_WOOL.equals(boneName)
                || boneName.startsWith("leg_wool_");
    }

    public static float clampHeadYaw(float rawHeadYawDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawHeadYawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadYawForStage(float rawHeadYawDeg, int stage) {
        float limit = stage >= 3 ? STAGE_3_MAX_HEAD_YAW_DEG : MAX_HEAD_YAW_DEG;
        return Mth.clamp(Mth.wrapDegrees(rawHeadYawDeg), -limit, limit);
    }

    public static float clampHeadPitch(float rawHeadPitchDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawHeadPitchDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }

    public static boolean isJebRainbow(@Nullable Sheep sheep) {
        return sheep != null && sheep.hasCustomName() && "jeb_".equals(sheep.getName().getString());
    }

    /**
     * Writes RGB wool tint multipliers in {@code [0, 1]} into {@code outRgb} (zero allocation) matching
     * vanilla Minecraft's 16 sheep dye colors and smooth {@code jeb_} rainbow cycling.
     */
    public static void fillWoolRgb(
            @Nullable DyeColor color,
            boolean jebRainbow,
            int entityId,
            int tickCount,
            float partialTick,
            float[] outRgb
    ) {
        if (jebRainbow) {
            int n = Math.floorDiv(tickCount, 25) + entityId;
            int count = DyeColor.values().length;
            float frac = ((tickCount % 25) + partialTick) / 25.0f;
            float[] a = Sheep.getColorArray(DyeColor.byId(Math.floorMod(n, count)));
            float[] b = Sheep.getColorArray(DyeColor.byId(Math.floorMod(n + 1, count)));
            outRgb[0] = a[0] * (1.0f - frac) + b[0] * frac;
            outRgb[1] = a[1] * (1.0f - frac) + b[1] * frac;
            outRgb[2] = a[2] * (1.0f - frac) + b[2] * frac;
            return;
        }
        DyeColor safeColor = color != null ? color : DyeColor.WHITE;
        float[] rgb = Sheep.getColorArray(safeColor);
        outRgb[0] = rgb[0];
        outRgb[1] = rgb[1];
        outRgb[2] = rgb[2];
    }

    /**
     * Convenience wrapper allocating a 3-element RGB array for {@link #fillWoolRgb}.
     */
    public static float[] computeWoolRgb(
            @Nullable DyeColor color,
            boolean jebRainbow,
            int entityId,
            int tickCount,
            float partialTick
    ) {
        float[] out = new float[3];
        fillWoolRgb(color, jebRainbow, entityId, tickCount, partialTick, out);
        return out;
    }
}
