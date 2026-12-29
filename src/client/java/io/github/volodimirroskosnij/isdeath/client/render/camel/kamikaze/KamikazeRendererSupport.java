package io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.camel.Camel;

/**
 * Client-side Kamikaze Camel detection and animation state resolution.
 */
public final class KamikazeRendererSupport {

    public static final String ANIM_SLEEP = "animation.kamikaze_camel.sleep";
    public static final String ANIM_FLIGHT = "animation.kamikaze_camel.flight";
    public static final String ANIM_ANGER = "animation.kamikaze_camel.anger";
    public static final float MAX_HEAD_YAW_DEGREES = 35.0f;

    public enum VisualState {
        SLEEP,
        FLIGHT,
        ANGER
    }

    private KamikazeRendererSupport() {
    }

    public static boolean isKamikaze(Camel camel) {
        if (camel == null || camel.isBaby()) {
            return false;
        }
        return camel instanceof IsDeathMobData data && KamikazeModule.ID.equals(data.isdeath$getVisualModuleId());
    }

    public static VisualState resolveVisualState(boolean sitting, boolean dashing, boolean onGround) {
        if (sitting && !dashing) {
            return VisualState.SLEEP;
        }
        if (dashing || !onGround) {
            return VisualState.FLIGHT;
        }
        return VisualState.ANGER;
    }

    public static VisualState resolveVisualState(Camel camel) {
        return resolveVisualState(camel.isCamelSitting(), camel.isDashing(), camel.onGround());
    }

    public static boolean shouldApplyHeadYaw(VisualState state) {
        return state != VisualState.SLEEP;
    }

    public static float clampHeadYaw(float netHeadYaw) {
        return Mth.clamp(Mth.wrapDegrees(netHeadYaw), -MAX_HEAD_YAW_DEGREES, MAX_HEAD_YAW_DEGREES);
    }
}
