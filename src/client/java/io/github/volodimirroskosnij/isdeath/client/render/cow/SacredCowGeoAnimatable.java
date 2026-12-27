package io.github.volodimirroskosnij.isdeath.client.render.cow;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * GeckoLib 4 replaced-entity animatable for the Sacred Cow ("Свята Корова").
 */
public final class SacredCowGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation IDLE_ANIM =
            RawAnimation.begin().thenLoop(SektantCowRendererSupport.SACRED_ANIM_IDLE);
    private static final RawAnimation WALK_ANIM =
            RawAnimation.begin().thenLoop(SektantCowRendererSupport.SACRED_ANIM_WALK);
    private static final RawAnimation FLEE_ANIM =
            RawAnimation.begin().thenLoop(SektantCowRendererSupport.SACRED_ANIM_FLEE);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.COW;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "locomotion", 4, state -> {
            Entity entity = state.getData(DataTickets.ENTITY);
            byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
            String chosen = SektantCowRendererSupport.resolveSacredLocomotionAnimation(state.isMoving(), flags);
            if (SektantCowRendererSupport.SACRED_ANIM_FLEE.equals(chosen)) {
                return state.setAndContinue(FLEE_ANIM);
            }
            if (SektantCowRendererSupport.SACRED_ANIM_WALK.equals(chosen)) {
                return state.setAndContinue(WALK_ANIM);
            }
            return state.setAndContinue(IDLE_ANIM);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
