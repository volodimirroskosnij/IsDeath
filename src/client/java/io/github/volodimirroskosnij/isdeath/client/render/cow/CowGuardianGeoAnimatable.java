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
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * GeckoLib 4 replaced-entity animatable for all 10 poor village Guardian Cow variants ("Покровитель").
 */
public final class CowGuardianGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation IDLE_ANIM =
            RawAnimation.begin().thenLoop(SektantCowRendererSupport.GUARDIAN_ANIM_IDLE);
    private static final RawAnimation WALK_ANIM =
            RawAnimation.begin().thenLoop(SektantCowRendererSupport.GUARDIAN_ANIM_WALK);
    private static final RawAnimation CHARGE_ANIM =
            RawAnimation.begin().thenLoop(SektantCowRendererSupport.GUARDIAN_ANIM_CHARGE);
    private static final RawAnimation HEADBUTT_ANIM =
            RawAnimation.begin().thenPlay(SektantCowRendererSupport.GUARDIAN_ANIM_HEADBUTT);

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
            String chosen = SektantCowRendererSupport.resolveGuardianLocomotionAnimation(state.isMoving(), flags);
            if (SektantCowRendererSupport.GUARDIAN_ANIM_CHARGE.equals(chosen)) {
                return state.setAndContinue(CHARGE_ANIM);
            }
            if (SektantCowRendererSupport.GUARDIAN_ANIM_WALK.equals(chosen)) {
                return state.setAndContinue(WALK_ANIM);
            }
            return state.setAndContinue(IDLE_ANIM);
        }));

        controllers.add(new AnimationController<>(this, "action", 2, state -> {
            Entity entity = state.getData(DataTickets.ENTITY);
            byte flags = entity instanceof IsDeathMobData data ? data.isdeath$getActionFlags() : 0;
            if (SektantCowRendererSupport.isGuardianHeadbutting(flags)) {
                return state.setAndContinue(HEADBUTT_ANIM);
            }
            state.getController().forceAnimationReset();
            return PlayState.STOP;
        }));
    }

    public boolean isHeadbuttPlaying(long instanceId) {
        AnimatableManager<?> manager = this.cache.getManagerForId(instanceId);
        if (manager == null) {
            return false;
        }
        AnimationController<?> controller = manager.getAnimationControllers().get("action");
        return controller != null && controller.getAnimationState() == AnimationController.State.RUNNING;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
