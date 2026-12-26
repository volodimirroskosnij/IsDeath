package io.github.volodimirroskosnij.isdeath.client.render.llama.surprise;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
 * GeckoLib 4 replaced-entity animatable for Surprise Llama ("Нежданчик") using 3 disjoint
 * controllers so locomotion, spit recoil, and individual flask-drop physics never conflict:
 * <ol>
 *   <li>{@code surprise_llama_move} — {@code idle} / {@code walk} (body, legs, hat_tip)</li>
 *   <li>{@code surprise_llama_action} — {@code charge_spit} (head only)</li>
 *   <li>{@code surprise_llama_flask} — {@code drop_flask_0..3} (individual side flask bones only)</li>
 * </ol>
 */
public final class SurpriseLlamaGeoAnimatable implements GeoReplacedEntity {

    public static final String ACTION_CONTROLLER_NAME = "surprise_llama_action";

    private static final RawAnimation IDLE_LOOP =
            RawAnimation.begin().thenLoop(SurpriseLlamaRendererSupport.ANIM_IDLE);
    private static final RawAnimation WALK_LOOP =
            RawAnimation.begin().thenLoop(SurpriseLlamaRendererSupport.ANIM_WALK);
    private static final RawAnimation HEAD_IDLE_LOOP =
            RawAnimation.begin().thenLoop(SurpriseLlamaRendererSupport.ANIM_HEAD_IDLE);
    private static final RawAnimation CHARGE_SPIT_ONCE =
            RawAnimation.begin().thenPlay(SurpriseLlamaRendererSupport.ANIM_CHARGE_SPIT);
    private static final RawAnimation[] DROP_FLASK_ANIMS = {
            RawAnimation.begin().thenPlayAndHold(SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS[0]),
            RawAnimation.begin().thenPlayAndHold(SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS[1]),
            RawAnimation.begin().thenPlayAndHold(SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS[2]),
            RawAnimation.begin().thenPlayAndHold(SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS[3])
    };

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.LLAMA;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "surprise_llama_move", 3, this::handleMoveAnimation));
        controllers.add(new AnimationController<>(this, ACTION_CONTROLLER_NAME, 2, this::handleSpitAnimation));
        controllers.add(new AnimationController<>(this, "surprise_llama_flask", 0, this::handleFlaskDropAnimation));
    }

    public boolean isSpitAnimationPlaying(long instanceId) {
        AnimationController<?> controller = this.cache.getManagerForId(instanceId)
                .getAnimationControllers()
                .get(ACTION_CONTROLLER_NAME);
        return controller != null
                && CHARGE_SPIT_ONCE.equals(controller.getCurrentRawAnimation())
                && !controller.hasAnimationFinished()
                && controller.getAnimationState() != AnimationController.State.STOPPED;
    }

    private PlayState handleMoveAnimation(AnimationState<SurpriseLlamaGeoAnimatable> state) {
        SurpriseLlamaRendererSupport.LocomotionState loco = SurpriseLlamaRendererSupport.resolveLocomotion(
                state.isMoving(), state.getLimbSwingAmount());
        return loco == SurpriseLlamaRendererSupport.LocomotionState.WALK
                ? state.setAndContinue(WALK_LOOP)
                : state.setAndContinue(IDLE_LOOP);
    }

    private PlayState handleSpitAnimation(AnimationState<SurpriseLlamaGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (!(entity instanceof IsDeathMobData data)) {
            return state.setAndContinue(HEAD_IDLE_LOOP);
        }
        AnimationController<SurpriseLlamaGeoAnimatable> controller = state.getController();
        boolean charging = (data.isdeath$getActionFlags() & SurpriseLlamaModule.ACTION_FLAG_CHARGING_SPIT) != 0;
        if (charging) {
            if (!CHARGE_SPIT_ONCE.equals(controller.getCurrentRawAnimation())
                    || controller.hasAnimationFinished()) {
                controller.forceAnimationReset();
            }
            return state.setAndContinue(CHARGE_SPIT_ONCE);
        }
        if (CHARGE_SPIT_ONCE.equals(controller.getCurrentRawAnimation())
                && !controller.hasAnimationFinished()
                && controller.getAnimationState() != AnimationController.State.STOPPED) {
            return state.setAndContinue(CHARGE_SPIT_ONCE);
        }
        return state.setAndContinue(HEAD_IDLE_LOOP);
    }

    private PlayState handleFlaskDropAnimation(AnimationState<SurpriseLlamaGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (!(entity instanceof IsDeathMobData data)) {
            return PlayState.STOP;
        }
        AnimationController<SurpriseLlamaGeoAnimatable> controller = state.getController();
        byte flags = data.isdeath$getActionFlags();
        boolean dropping = (flags & SurpriseLlamaModule.ACTION_FLAG_DROPPING_FLASK) != 0;
        int flasks = Mth.clamp(
                (flags & SurpriseLlamaModule.ACTION_FLASKS_MASK) >>> SurpriseLlamaModule.ACTION_FLASKS_SHIFT,
                0,
                SurpriseLlamaModule.MAX_SIDE_FLASKS
        );
        int droppingIdx = SurpriseLlamaModule.getDroppingFlaskIndex(dropping, flasks);
        if (droppingIdx >= 0 && droppingIdx < DROP_FLASK_ANIMS.length) {
            RawAnimation targetAnim = DROP_FLASK_ANIMS[droppingIdx];
            if (!targetAnim.equals(controller.getCurrentRawAnimation())) {
                controller.forceAnimationReset();
            }
            return state.setAndContinue(targetAnim);
        }
        if (controller.getAnimationState() != AnimationController.State.STOPPED) {
            controller.forceAnimationReset();
        }
        return PlayState.STOP;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
