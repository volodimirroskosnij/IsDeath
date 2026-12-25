package io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import net.minecraft.world.entity.animal.camel.Camel;

/**
 * Client-side Kamikaze Camel detection and animation state resolution.
 */
public final class KamikazeRendererSupport {

    public static final String ANIM_SLEEP = "animation.kamikaze_camel.sleep";
    public static final String ANIM_FLIGHT = "animation.kamikaze_camel.flight";
    public static final String ANIM_ANGER = "animation.kamikaze_camel.anger";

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
        return camel instanceof IsDeathMobData data && KamikazeModule.ID.equals(data.isdeath$getModuleId());
    }

    public static VisualState resolveVisualState(Camel camel) {
        if (camel.isCamelSitting() && !camel.isDashing()) {
            return VisualState.SLEEP;
        }
        if (camel.isDashing() || !camel.onGround()) {
            return VisualState.FLIGHT;
        }
        return VisualState.ANGER;
    }
}
