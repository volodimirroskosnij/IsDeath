package io.github.volodimirroskosnij.isdeath.client.render.llama.surprise;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.horse.Llama;
import org.jetbrains.annotations.Nullable;

/**
 * Pure visual-state resolver, flask-bone visibility mapping, per-bottle random potion color palette,
 * and animation constants for {@link SurpriseLlamaGeoRenderer}.
 */
public final class SurpriseLlamaRendererSupport {

    public static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/llama/surprise_llama_glowmask.png");

    public static final String ANIM_IDLE = "animation.surprise_llama.idle";
    public static final String ANIM_WALK = "animation.surprise_llama.walk";
    public static final String ANIM_HEAD_IDLE = "animation.surprise_llama.head_idle";
    public static final String ANIM_CHARGE_SPIT = "animation.surprise_llama.charge_spit";

    public static final String[] ANIM_DROP_FLASKS = {
            "animation.surprise_llama.drop_flask_0",
            "animation.surprise_llama.drop_flask_1",
            "animation.surprise_llama.drop_flask_2",
            "animation.surprise_llama.drop_flask_3"
    };

    public static final String[] FLASK_BONE_NAMES = {
            "flask_left_front",
            "flask_right_front",
            "flask_left_back",
            "flask_right_back"
    };

    public static final String[] LIQUID_BONE_NAMES = {
            "liquid_left_front",
            "liquid_right_front",
            "liquid_left_back",
            "liquid_right_back",
            "liquid_back_center",
            "liquid_back_left",
            "liquid_back_right"
    };

    private static final Map<String, Integer> LIQUID_BONE_SLOTS = Map.of(
            "liquid_left_front", 0,
            "liquid_right_front", 1,
            "liquid_left_back", 2,
            "liquid_right_back", 3,
            "liquid_back_center", 4,
            "liquid_back_left", 5,
            "liquid_back_right", 6
    );

    /**
     * 16 vibrant Minecraft-styled potion colors assigned uniquely &amp; randomly to each of the 7 flasks
     * on every Surprise Llama instance based on its UUID.
     */
    public static final int[] POTION_PALETTE_RGB = {
            0x38EB42, // Poison Emerald
            0xFF2E54, // Instant Health Crimson
            0x2CE6FF, // Swiftness Cyan
            0xFF42D6, // Regeneration Magenta
            0xFF941A, // Fire Resistance Orange
            0x5266FF, // Night Vision Indigo
            0x8BFF26, // Leaping Lime
            0xFFD426, // Absorption Gold
            0x1CE8B5, // Water Breathing Aqua
            0xA842FF, // Arcane Violet
            0xFF6699, // Rose Pink
            0x4DFFCC, // Mint Turquoise
            0xE63B2E, // Strength Scarlet
            0x66B3FF, // Sky Potion Blue
            0xFFEE55, // Glowing Yellow
            0xD94CFF  // Levitation Orchid
    };

    public static final float MAX_HEAD_YAW_DEG = 50.0f;
    public static final float MAX_HEAD_PITCH_DEG = 35.0f;
    public static final float MIN_WALK_LIMB_SWING = 0.05f;

    public enum LocomotionState {
        IDLE,
        WALK
    }

    private SurpriseLlamaRendererSupport() {
    }

    public static boolean isSurpriseLlama(@Nullable Llama llama) {
        return llama instanceof IsDeathMobData data
                && SurpriseLlamaModule.ID.equals(data.isdeath$getVisualModuleId());
    }

    public static boolean isEffectivelyMoving(boolean movingFlag, float limbSwingAmount) {
        return movingFlag || limbSwingAmount > MIN_WALK_LIMB_SWING;
    }

    public static LocomotionState resolveLocomotion(boolean movingFlag, float limbSwingAmount) {
        return isEffectivelyMoving(movingFlag, limbSwingAmount) ? LocomotionState.WALK : LocomotionState.IDLE;
    }

    public static boolean isFlaskBoneHidden(int flasksRemaining, int flaskIndex) {
        return !SurpriseLlamaModule.isFlaskVisible(flasksRemaining, flaskIndex);
    }

    /**
     * Returns the slot index ({@code 0..6}) for a tintable potion liquid bone, or {@code -1} for non-liquid bones.
     */
    public static int getLiquidBoneSlot(String boneName) {
        Integer slot = LIQUID_BONE_SLOTS.get(boneName);
        return slot == null ? -1 : slot;
    }

    /**
     * Picks a vibrant, non-repeating random potion RGB color for flask slot {@code 0..6} on a specific Llama UUID
     * via deterministic Fisher-Yates permutation over {@link #POTION_PALETTE_RGB}.
     */
    public static int getPotionColorRgb(UUID llamaUuid, int flaskSlot) {
        int n = POTION_PALETTE_RGB.length;
        int clampedSlot = Math.floorMod(flaskSlot, LIQUID_BONE_NAMES.length);
        long seed = llamaUuid.getMostSignificantBits() ^ (llamaUuid.getLeastSignificantBits() * 0x9E3779B97F4A7C15L);
        int[] indices = new int[n];
        for (int i = 0; i < n; i++) {
            indices[i] = i;
        }
        // Partial Fisher-Yates shuffle guarantees all 7 flasks on the same llama get 7 distinct random colors!
        for (int i = 0; i <= clampedSlot; i++) {
            seed = mix64(seed + i * 0xBF58476D1CE4E5B9L);
            int remaining = n - i;
            int pick = i + Math.floorMod((int) (seed ^ (seed >>> 32)), remaining);
            int tmp = indices[i];
            indices[i] = indices[pick];
            indices[pick] = tmp;
        }
        return POTION_PALETTE_RGB[indices[clampedSlot]];
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public static float clampHeadYaw(float yawDeg) {
        return Mth.clamp(Mth.wrapDegrees(yawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadPitch(float pitchDeg) {
        return Mth.clamp(Mth.wrapDegrees(pitchDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }
}
