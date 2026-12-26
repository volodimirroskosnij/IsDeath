package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;

/**
 * Client-side helpers for detecting Mole zombies, choosing deterministic UUID textures,
 * and resolving GeckoLib animation states.
 */
public final class MoleRendererSupport {

    public static final String ANIM_IDLE = "animation.mole_zombie.idle";
    public static final String ANIM_WALK = "animation.mole_zombie.walk";
    public static final String ANIM_CHASE = "animation.mole_zombie.chase";
    public static final String ANIM_MINING = "animation.mole_zombie.mining";
    public static final String ANIM_ATTACK = "animation.mole_zombie.attack";
    public static final String ANIM_CLIMB = "animation.mole_zombie.climb";

    public static final String RIGHT_HAND_ITEM_BONE = "right_hand_item";
    public static final float MOVING_LIMB_THRESHOLD = 0.08f;
    public static final float MAX_HEAD_YAW_DEGREES = 45.0f;
    public static final float MAX_HEAD_PITCH_DEGREES = 35.0f;

    private static final ResourceLocation[] MOLE_TEXTURES = new ResourceLocation[] {
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/undeadminer_a.png"),
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/undeadminer_b.png"),
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/undeadminer_c.png")
    };

    public static final ResourceLocation DEFAULT_TEXTURE = MOLE_TEXTURES[0];

    public static final ResourceLocation HEADLAMP_GLOW_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/mole_headlamp_glow.png");

    public enum LocomotionState {
        CLIMB,
        MINING,
        CHASE,
        WALK,
        IDLE
    }

    public enum AnimationAction {
        CLIMB,
        MINING,
        ATTACK_START,
        ATTACK_CONTINUE,
        CHASE,
        WALK,
        IDLE
    }

    private MoleRendererSupport() {
    }

    public static boolean isMole(Zombie zombie) {
        return zombie != null
                && zombie.getType() == EntityType.ZOMBIE
                && !zombie.isBaby()
                && zombie instanceof IsDeathMobData data
                && MoleModule.ID.equals(data.isdeath$getModuleId());
    }

    public static boolean isMiningFlags(byte actionFlags) {
        return (actionFlags & MoleModule.ACTION_FLAG_MINING) != 0;
    }

    public static boolean isMining(Zombie zombie) {
        return zombie instanceof IsDeathMobData data && isMiningFlags(data.isdeath$getActionFlags());
    }

    public static boolean isMeleeAttacking(boolean swinging, byte actionFlags) {
        return swinging && !isMiningFlags(actionFlags);
    }

    public static boolean isMeleeAttacking(Zombie zombie) {
        return zombie.swinging && !isMining(zombie);
    }

    public static boolean isEffectivelyMoving(boolean controllerMoving, float limbSwingAmount) {
        return controllerMoving || limbSwingAmount > MOVING_LIMB_THRESHOLD;
    }

    public static LocomotionState resolveLocomotionState(
            boolean onClimbable,
            boolean mining,
            boolean aggressive,
            boolean moving
    ) {
        if (onClimbable) {
            return LocomotionState.CLIMB;
        }
        if (mining) {
            return LocomotionState.MINING;
        }
        if (moving && aggressive) {
            return LocomotionState.CHASE;
        }
        if (moving) {
            return LocomotionState.WALK;
        }
        return LocomotionState.IDLE;
    }

    public static LocomotionState resolveLocomotionState(Zombie zombie, boolean moving) {
        return resolveLocomotionState(zombie.onClimbable(), isMining(zombie), zombie.isAggressive(), moving);
    }

    public static AnimationAction resolveEffectiveAction(
            boolean onClimbable,
            boolean mining,
            boolean meleeSwinging,
            boolean attackCurrentlyPlaying,
            boolean aggressive,
            boolean moving
    ) {
        if (onClimbable) {
            return AnimationAction.CLIMB;
        }
        if (mining) {
            return AnimationAction.MINING;
        }
        if (meleeSwinging) {
            return attackCurrentlyPlaying ? AnimationAction.ATTACK_CONTINUE : AnimationAction.ATTACK_START;
        }
        if (attackCurrentlyPlaying) {
            return AnimationAction.ATTACK_CONTINUE;
        }
        return switch (resolveLocomotionState(false, false, aggressive, moving)) {
            case CHASE -> AnimationAction.CHASE;
            case WALK -> AnimationAction.WALK;
            case IDLE -> AnimationAction.IDLE;
            case CLIMB -> AnimationAction.CLIMB;
            case MINING -> AnimationAction.MINING;
        };
    }

    public static float clampHeadYaw(float netHeadYaw) {
        return Mth.clamp(Mth.wrapDegrees(netHeadYaw), -MAX_HEAD_YAW_DEGREES, MAX_HEAD_YAW_DEGREES);
    }

    public static float clampHeadPitch(float headPitch) {
        return Mth.clamp(Mth.wrapDegrees(headPitch), -MAX_HEAD_PITCH_DEGREES, MAX_HEAD_PITCH_DEGREES);
    }

    public static int getTextureVariantCount() {
        return MOLE_TEXTURES.length;
    }

    public static ResourceLocation getTextureForUuid(UUID uuid) {
        long hash = uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits();
        int index = Math.floorMod(hash, MOLE_TEXTURES.length);
        return MOLE_TEXTURES[index];
    }
}
