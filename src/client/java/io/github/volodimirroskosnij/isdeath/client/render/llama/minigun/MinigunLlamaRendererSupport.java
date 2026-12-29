package io.github.volodimirroskosnij.isdeath.client.render.llama.minigun;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.horse.Llama;
import org.jetbrains.annotations.Nullable;

/**
 * Pure visual-state resolvers (disjoint body locomotion/collapse controller + weapon barrel controller),
 * full-body turret rotation rules, and animation constants for {@link MinigunLlamaGeoRenderer}.
 */
public final class MinigunLlamaRendererSupport {

    public static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/llama/minigun_llama_glowmask.png");

    public static final String ANIM_IDLE = "animation.minigun_llama.idle";
    public static final String ANIM_WALK = "animation.minigun_llama.walk";
    public static final String ANIM_FIRING_STANCE = "animation.minigun_llama.firing_stance";
    public static final String ANIM_SPINUP = "animation.minigun_llama.spinup";
    public static final String ANIM_FIRING = "animation.minigun_llama.firing";
    public static final String ANIM_FALL_DOWN = "animation.minigun_llama.fall_down";
    public static final String ANIM_EXHAUSTED = "animation.minigun_llama.exhausted";
    public static final String ANIM_STAND_UP = "animation.minigun_llama.stand_up";

    public static final float MAX_HEAD_YAW_DEG = 50.0f;
    public static final float MAX_HEAD_PITCH_DEG = 35.0f;
    public static final float MIN_WALK_LIMB_SWING = 0.05f;

    public enum BodyState {
        IDLE,
        WALK,
        FIRING_STANCE,
        FALL_DOWN,
        EXHAUSTED,
        STAND_UP
    }

    public enum WeaponState {
        IDLE,
        SPINUP,
        FIRING
    }

    private MinigunLlamaRendererSupport() {
    }

    public static boolean isMinigunLlama(@Nullable Llama llama) {
        return llama instanceof IsDeathMobData data
                && MinigunLlamaModule.ID.equals(data.isdeath$getVisualModuleId());
    }

    public static boolean isEffectivelyMoving(boolean movingFlag, float limbSwingAmount) {
        return movingFlag || limbSwingAmount > MIN_WALK_LIMB_SWING;
    }

    /**
     * Resolves lower-body &amp; full-body collapse/recovery animation state:
     * while walking AND firing, legs smoothly play {@link BodyState#WALK} instead of sliding stiffly!
     */
    public static BodyState resolveBodyState(
            boolean exhausted,
            boolean fallingDown,
            boolean standingUp,
            boolean firing,
            boolean spinup,
            boolean moving
    ) {
        if (exhausted) {
            if (fallingDown) {
                return BodyState.FALL_DOWN;
            }
            if (standingUp) {
                return BodyState.STAND_UP;
            }
            return BodyState.EXHAUSTED;
        }
        if (moving) {
            return BodyState.WALK;
        }
        if (firing || spinup) {
            return BodyState.FIRING_STANCE;
        }
        return BodyState.IDLE;
    }

    public static BodyState resolveBodyState(Llama llama, boolean moving) {
        if (!(llama instanceof IsDeathMobData data)) {
            return moving ? BodyState.WALK : BodyState.IDLE;
        }
        byte flags = data.isdeath$getActionFlags();
        return resolveBodyState(
                (flags & MinigunLlamaModule.ACTION_FLAG_EXHAUSTED) != 0,
                (flags & MinigunLlamaModule.ACTION_FLAG_FALLING_DOWN) != 0,
                (flags & MinigunLlamaModule.ACTION_FLAG_STANDING_UP) != 0,
                (flags & MinigunLlamaModule.ACTION_FLAG_FIRING) != 0,
                (flags & MinigunLlamaModule.ACTION_FLAG_SPINUP) != 0,
                moving
        );
    }

    /**
     * Resolves independent weapon-rig controller state (barrel rotor, head recoil, ammo packs)
     * so barrels spin smoothly on top of walking legs and yield full control during exhaustion.
     */
    public static WeaponState resolveWeaponState(boolean exhausted, boolean firing, boolean spinup) {
        if (exhausted) {
            return WeaponState.IDLE;
        }
        if (firing) {
            return WeaponState.FIRING;
        }
        if (spinup) {
            return WeaponState.SPINUP;
        }
        return WeaponState.IDLE;
    }

    public static WeaponState resolveWeaponState(Llama llama) {
        if (!(llama instanceof IsDeathMobData data)) {
            return WeaponState.IDLE;
        }
        byte flags = data.isdeath$getActionFlags();
        return resolveWeaponState(
                (flags & MinigunLlamaModule.ACTION_FLAG_EXHAUSTED) != 0,
                (flags & MinigunLlamaModule.ACTION_FLAG_FIRING) != 0,
                (flags & MinigunLlamaModule.ACTION_FLAG_SPINUP) != 0
        );
    }

    /**
     * When spinning up or firing, the ENTIRE Minigun Llama body rotates like a turret to follow head yaw,
     * so head yaw is NOT applied twice on top of body rotation.
     */
    public static boolean shouldSpinFullBodyWithHead(byte actionFlags) {
        boolean exhausted = (actionFlags & MinigunLlamaModule.ACTION_FLAG_EXHAUSTED) != 0;
        if (exhausted) {
            return false;
        }
        return (actionFlags & (MinigunLlamaModule.ACTION_FLAG_SPINUP | MinigunLlamaModule.ACTION_FLAG_FIRING)) != 0;
    }

    public static float clampHeadYaw(float yawDeg) {
        return Mth.clamp(Mth.wrapDegrees(yawDeg), -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG);
    }

    public static float clampHeadPitch(float pitchDeg) {
        return Mth.clamp(Mth.wrapDegrees(pitchDeg), -MAX_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG);
    }
}
