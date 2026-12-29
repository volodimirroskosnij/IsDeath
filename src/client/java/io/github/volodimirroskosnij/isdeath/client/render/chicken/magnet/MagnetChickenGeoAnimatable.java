package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * GeckoLib 4 {@link GeoReplacedEntity} animatable driving world {@code magnet} Chicken
 * {@code idle}, {@code walk}, and airborne {@code fly} animations.
 */
public final class MagnetChickenGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation ANIM_IDLE =
            RawAnimation.begin().thenLoop("animation.magnet_chicken.idle");
    private static final RawAnimation ANIM_WALK =
            RawAnimation.begin().thenLoop("animation.magnet_chicken.walk");
    private static final RawAnimation ANIM_FLY =
            RawAnimation.begin().thenLoop("animation.magnet_chicken.fly");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private MagnetPole renderPole = MagnetPole.RED;

    public MagnetPole getRenderPole() {
        return this.renderPole;
    }

    public void setRenderPole(MagnetPole pole) {
        this.renderPole = pole != null ? pole : MagnetPole.RED;
    }

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.CHICKEN;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "locomotion", 2, state -> {
            Entity entity = state.getData(DataTickets.ENTITY);
            if (entity instanceof Chicken chicken) {
                boolean flying = MagnetChickenModule.isFlyingVisual(chicken)
                        || (!chicken.onGround() && chicken.getDeltaMovement().y < -0.02);
                if (flying) {
                    return state.setAndContinue(ANIM_FLY);
                }
            }
            if (state.isMoving()) {
                return state.setAndContinue(ANIM_WALK);
            }
            return state.setAndContinue(ANIM_IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
