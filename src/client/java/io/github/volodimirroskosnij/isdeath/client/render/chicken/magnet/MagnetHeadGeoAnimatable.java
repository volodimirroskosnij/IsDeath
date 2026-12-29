package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Dedicated GeckoLib 4 {@link GeoAnimatable} for the separate head-perched {@code magnet}
 * Chicken model, alternating between cozy {@code head_idle} and lively {@code head_alert}.
 */
public final class MagnetHeadGeoAnimatable implements GeoAnimatable {

    private static final RawAnimation ANIM_HEAD_IDLE =
            RawAnimation.begin().thenLoop("animation.magnet_chicken.head_idle");
    private static final RawAnimation ANIM_HEAD_ALERT =
            RawAnimation.begin().thenLoop("animation.magnet_chicken.head_alert");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private MagnetPole pole = MagnetPole.RED;
    private boolean charged;
    private boolean alertPose;
    private double renderTick;

    public MagnetPole getPole() {
        return this.pole;
    }

    public boolean isCharged() {
        return this.charged;
    }

    public double getRenderTick() {
        return this.renderTick;
    }

    public void updateRenderContext(MagnetPole pole, boolean charged, boolean alertPose, double renderTick) {
        this.pole = pole != null ? pole : MagnetPole.RED;
        this.charged = charged;
        this.alertPose = alertPose;
        this.renderTick = renderTick;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "head_pose", 4, state ->
                state.setAndContinue(this.alertPose ? ANIM_HEAD_ALERT : ANIM_HEAD_IDLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public double getTick(Object object) {
        return this.renderTick;
    }
}
