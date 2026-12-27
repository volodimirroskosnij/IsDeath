package io.github.volodimirroskosnij.isdeath.client.render.cow;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Pure client-side animation resolver, head-tracking clamp, resource registry, and precomputed
 * per-variant 3D accessory visibility masks for the Sacred Cow and all 10 poor village Guardian Cow variants.
 */
public final class SektantCowRendererSupport {

    public static final ResourceLocation SACRED_MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/sacred_cow.geo.json");
    public static final ResourceLocation SACRED_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/cow/sacred_cow.png");
    public static final ResourceLocation SACRED_GLOW_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/cow/sacred_cow_glowmask.png");
    public static final ResourceLocation SACRED_ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/sacred_cow.animation.json");

    public static final ResourceLocation GUARDIAN_MODEL =
            new ResourceLocation(IsDeath.MOD_ID, "geo/entity/cow_guardian.geo.json");
    public static final ResourceLocation GUARDIAN_ANIMATIONS =
            new ResourceLocation(IsDeath.MOD_ID, "animations/entity/cow_guardian.animation.json");

    public static final String SACRED_ANIM_IDLE = "animation.sacred_cow.idle";
    public static final String SACRED_ANIM_WALK = "animation.sacred_cow.walk";
    public static final String SACRED_ANIM_FLEE = "animation.sacred_cow.flee";

    public static final String GUARDIAN_ANIM_IDLE = "animation.cow_guardian.idle";
    public static final String GUARDIAN_ANIM_WALK = "animation.cow_guardian.walk";
    public static final String GUARDIAN_ANIM_CHARGE = "animation.cow_guardian.charge";
    public static final String GUARDIAN_ANIM_HEADBUTT = "animation.cow_guardian.headbutt";

    public static final float MAX_HEAD_YAW_DEG = 50.0f;
    public static final float MAX_HEAD_PITCH_DEG = 35.0f;

    public static final List<String> ALL_GUARDIAN_OPTIONAL_BONES = List.of(
            "neck_bell",
            "neck_scarf",
            "neck_wood_totem",
            "side_hay_pouch",
            "side_basket",
            "side_stick",
            "side_satchel",
            "side_wood_bundle",
            "side_flour_sacks",
            "mouth_straw",
            "hat_straw",
            "hat_kerchief",
            "hat_bucket",
            "hat_hood",
            "hat_flower_wreath",
            "hat_bandage",
            "hat_flatcap",
            "ear_twig",
            "hat_ushanka",
            "leg_wrap_rf",
            "leg_wrap_lf",
            "leg_wrap_rh",
            "leg_wrap_lh"
    );

    private static final List<Set<String>> GUARDIAN_VARIANT_BONES = List.of(
            // 0. Сінокоска (straw hat, chewed straw, rusty bell, hay pouch, leg wraps)
            Set.of("hat_straw", "mouth_straw", "neck_bell", "side_hay_pouch", "leg_wrap_rf", "leg_wrap_lh"),
            // 1. Бабуся-Хустка (babushka kerchief, bell, carrot wicker basket)
            Set.of("hat_kerchief", "neck_bell", "side_basket", "leg_wrap_lf"),
            // 2. Відро-Лицар (crooked wooden bucket helmet, wooden stick, leg wraps)
            Set.of("hat_bucket", "side_stick", "leg_wrap_rf", "leg_wrap_lf", "leg_wrap_rh"),
            // 3. Пастушка (patched burlap hood, travel satchel)
            Set.of("hat_hood", "side_satchel", "leg_wrap_rh", "leg_wrap_lh"),
            // 4. Польова (wildflower wreath, chewed straw, bell, hay pouch)
            Set.of("hat_flower_wreath", "mouth_straw", "neck_bell", "side_hay_pouch"),
            // 5. Хуліган-Бинт (slanted eye bandage, scarf, firewood bundle)
            Set.of("hat_bandage", "neck_scarf", "side_wood_bundle", "leg_wrap_rf", "leg_wrap_lh"),
            // 6. Мірошник (flour-dusted flat cap, double flour sacks)
            Set.of("hat_flatcap", "side_flour_sacks", "leg_wrap_lf", "leg_wrap_rh"),
            // 7. Ряба-Латана (patchwork quilt + golden wheat sprig behind ear, scarf, bell, hay pouch)
            Set.of("ear_twig", "neck_scarf", "neck_bell", "side_hay_pouch", "leg_wrap_rf"),
            // 8. Грибник (shabby winter ushanka, mushroom wicker basket)
            Set.of("hat_ushanka", "side_basket", "leg_wrap_rf", "leg_wrap_lf"),
            // 9. Паломник (reed pilgrim hat, carved wooden Totem amulet, staff, satchel)
            Set.of("hat_straw", "neck_wood_totem", "side_stick", "side_satchel", "leg_wrap_rh", "leg_wrap_lh")
    );

    private static final boolean[][] GUARDIAN_VARIANT_MASKS = buildVisibilityMasks();
    private static final ResourceLocation[] GUARDIAN_TEXTURES = buildGuardianTextures();

    private SektantCowRendererSupport() {
    }

    private static boolean[][] buildVisibilityMasks() {
        int boneCount = ALL_GUARDIAN_OPTIONAL_BONES.size();
        boolean[][] masks = new boolean[SektantCowMath.GUARDIAN_VARIANT_COUNT][boneCount];
        for (int v = 0; v < masks.length; v++) {
            Set<String> visible = GUARDIAN_VARIANT_BONES.get(v);
            for (int b = 0; b < boneCount; b++) {
                masks[v][b] = visible.contains(ALL_GUARDIAN_OPTIONAL_BONES.get(b));
            }
        }
        return masks;
    }

    private static ResourceLocation[] buildGuardianTextures() {
        ResourceLocation[] array = new ResourceLocation[SektantCowMath.GUARDIAN_VARIANT_COUNT];
        for (int i = 0; i < array.length; i++) {
            array[i] = new ResourceLocation(IsDeath.MOD_ID, "textures/entity/cow/cow_guardian_" + i + ".png");
        }
        return array;
    }

    public static ResourceLocation getGuardianTexture(int variant) {
        return GUARDIAN_TEXTURES[SektantCowMath.clampVariant(variant)];
    }

    public static Set<String> getVisibleOptionalBones(int variant) {
        return GUARDIAN_VARIANT_BONES.get(SektantCowMath.clampVariant(variant));
    }

    /**
     * Precomputed zero-allocation visibility mask parallel to {@link #ALL_GUARDIAN_OPTIONAL_BONES}.
     */
    static boolean[] getVisibilityMask(int variant) {
        return GUARDIAN_VARIANT_MASKS[SektantCowMath.clampVariant(variant)];
    }

    public static String resolveSacredLocomotionAnimation(boolean moving, byte actionFlags) {
        boolean fleeing = (actionFlags & SektantCowMath.ACTION_FLAG_ACTIVE_MOVE) != 0;
        if (fleeing) {
            return SACRED_ANIM_FLEE;
        }
        return moving ? SACRED_ANIM_WALK : SACRED_ANIM_IDLE;
    }

    public static String resolveGuardianLocomotionAnimation(boolean moving, byte actionFlags) {
        boolean charging = (actionFlags & SektantCowMath.ACTION_FLAG_ACTIVE_MOVE) != 0;
        if (charging && moving) {
            return GUARDIAN_ANIM_CHARGE;
        }
        return moving ? GUARDIAN_ANIM_WALK : GUARDIAN_ANIM_IDLE;
    }

    public static boolean isGuardianHeadbutting(byte actionFlags) {
        return (actionFlags & SektantCowMath.ACTION_FLAG_HEADBUTT) != 0;
    }

    public static float clampHeadYaw(float rawYawDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawYawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadPitch(float rawPitchDeg) {
        return Mth.clamp(Mth.wrapDegrees(rawPitchDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }
}
