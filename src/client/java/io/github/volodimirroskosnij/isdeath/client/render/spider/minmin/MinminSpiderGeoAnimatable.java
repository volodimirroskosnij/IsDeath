package io.github.volodimirroskosnij.isdeath.client.render.spider.minmin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.CaveSpider;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * GeckoLib 4 animatable for {@code minmin} Cave Spider with two independent controllers:
 * locomotion ({@code idle / skitter / climb}) and action overlay ({@code bite / breed_pulse}).
 */
public final class MinminSpiderGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation IDLE =
            RawAnimation.begin().thenLoop(MinminSpiderRendererSupport.ANIM_IDLE);
    private static final RawAnimation SKITTER =
            RawAnimation.begin().thenLoop(MinminSpiderRendererSupport.ANIM_SKITTER);
    private static final RawAnimation CLIMB =
            RawAnimation.begin().thenLoop(MinminSpiderRendererSupport.ANIM_CLIMB);
    private static final RawAnimation BITE =
            RawAnimation.begin().thenPlay(MinminSpiderRendererSupport.ANIM_BITE);
    private static final RawAnimation BREED_PULSE =
            RawAnimation.begin().thenLoop(MinminSpiderRendererSupport.ANIM_BREED_PULSE);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.CAVE_SPIDER;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "minmin_move", 2, this::movePredicate));
        controllers.add(new AnimationController<>(this, "minmin_action", 1, this::actionPredicate));
    }

    private PlayState movePredicate(AnimationState<MinminSpiderGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
        boolean climbing = MinminSpiderRendererSupport.isClimbingFlags(flags)
                || (entity instanceof CaveSpider spider && spider.isClimbing());
        String anim = MinminSpiderRendererSupport.resolveLocomotionAnimation(climbing, state.isMoving());
        if (MinminSpiderRendererSupport.ANIM_CLIMB.equals(anim)) {
            return state.setAndContinue(CLIMB);
        }
        if (MinminSpiderRendererSupport.ANIM_SKITTER.equals(anim)) {
            return state.setAndContinue(SKITTER);
        }
        return state.setAndContinue(IDLE);
    }

    private PlayState actionPredicate(AnimationState<MinminSpiderGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
        if (MinminSpiderRendererSupport.isBitingFlags(flags)) {
            return state.setAndContinue(BITE);
        }
        if (MinminSpiderRendererSupport.isBreedingFlags(flags)) {
            return state.setAndContinue(BREED_PULSE);
        }
        return PlayState.STOP;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
