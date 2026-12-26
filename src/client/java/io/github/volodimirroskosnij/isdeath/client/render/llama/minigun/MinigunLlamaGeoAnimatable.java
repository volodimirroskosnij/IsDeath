package io.github.volodimirroskosnij.isdeath.client.render.llama.minigun;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Llama;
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
 * GeckoLib 4 replaced-entity animatable for Minigun Llama using 2 disjoint controllers so walking
 * while firing stays silky smooth and full-body collapse/stand-up transitions play from start to finish:
 * <ol>
 *   <li>{@code minigun_llama_body} — {@code idle}, {@code walk}, {@code firing_stance} (body &amp; legs only)
 *       plus full-skeleton {@code fall_down}, {@code exhausted}, and {@code stand_up}</li>
 *   <li>{@code minigun_llama_weapon} — {@code spinup} and {@code firing} (barrel rotor, head recoil, ammo packs)</li>
 * </ol>
 */
public final class MinigunLlamaGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation IDLE_LOOP =
            RawAnimation.begin().thenLoop(MinigunLlamaRendererSupport.ANIM_IDLE);
    private static final RawAnimation WALK_LOOP =
            RawAnimation.begin().thenLoop(MinigunLlamaRendererSupport.ANIM_WALK);
    private static final RawAnimation FIRING_STANCE_LOOP =
            RawAnimation.begin().thenLoop(MinigunLlamaRendererSupport.ANIM_FIRING_STANCE);
    private static final RawAnimation SPINUP_LOOP =
            RawAnimation.begin().thenLoop(MinigunLlamaRendererSupport.ANIM_SPINUP);
    private static final RawAnimation FIRING_LOOP =
            RawAnimation.begin().thenLoop(MinigunLlamaRendererSupport.ANIM_FIRING);
    private static final RawAnimation FALL_DOWN_HOLD =
            RawAnimation.begin().thenPlayAndHold(MinigunLlamaRendererSupport.ANIM_FALL_DOWN);
    private static final RawAnimation EXHAUSTED_LOOP =
            RawAnimation.begin().thenLoop(MinigunLlamaRendererSupport.ANIM_EXHAUSTED);
    private static final RawAnimation STAND_UP_HOLD =
            RawAnimation.begin().thenPlayAndHold(MinigunLlamaRendererSupport.ANIM_STAND_UP);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.LLAMA;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "minigun_llama_body", 3, this::handleBodyAnimation));
        controllers.add(new AnimationController<>(this, "minigun_llama_weapon", 2, this::handleWeaponAnimation));
    }

    private PlayState handleBodyAnimation(AnimationState<MinigunLlamaGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (!(entity instanceof Llama llama)) {
            return state.setAndContinue(IDLE_LOOP);
        }
        boolean moving = MinigunLlamaRendererSupport.isEffectivelyMoving(
                state.isMoving(), state.getLimbSwingAmount());
        AnimationController<MinigunLlamaGeoAnimatable> controller = state.getController();
        return switch (MinigunLlamaRendererSupport.resolveBodyState(llama, moving)) {
            case FALL_DOWN -> playOneShot(state, controller, FALL_DOWN_HOLD);
            case EXHAUSTED -> state.setAndContinue(EXHAUSTED_LOOP);
            case STAND_UP -> playOneShot(state, controller, STAND_UP_HOLD);
            case WALK -> state.setAndContinue(WALK_LOOP);
            case FIRING_STANCE -> state.setAndContinue(FIRING_STANCE_LOOP);
            case IDLE -> state.setAndContinue(IDLE_LOOP);
        };
    }

    private PlayState handleWeaponAnimation(AnimationState<MinigunLlamaGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (!(entity instanceof Llama llama)) {
            return PlayState.STOP;
        }
        AnimationController<MinigunLlamaGeoAnimatable> controller = state.getController();
        return switch (MinigunLlamaRendererSupport.resolveWeaponState(llama)) {
            case FIRING -> state.setAndContinue(FIRING_LOOP);
            case SPINUP -> state.setAndContinue(SPINUP_LOOP);
            case IDLE -> {
                if (controller.getAnimationState() != AnimationController.State.STOPPED) {
                    controller.forceAnimationReset();
                }
                yield PlayState.STOP;
            }
        };
    }

    private static PlayState playOneShot(
            AnimationState<MinigunLlamaGeoAnimatable> state,
            AnimationController<MinigunLlamaGeoAnimatable> controller,
            RawAnimation target
    ) {
        if (!target.equals(controller.getCurrentRawAnimation())) {
            controller.forceAnimationReset();
        }
        return state.setAndContinue(target);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
