package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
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
 * GeckoLib 4 replaced-entity animatable for Mole Zombie driving all 6 full-body animations
 * ({@code idle}, {@code walk}, {@code chase}, {@code mining}, {@code attack}, {@code climb})
 * on a single smoothly-blended controller.
 */
public final class MoleZombieGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation IDLE_LOOP =
            RawAnimation.begin().thenLoop(MoleRendererSupport.ANIM_IDLE);
    private static final RawAnimation WALK_LOOP =
            RawAnimation.begin().thenLoop(MoleRendererSupport.ANIM_WALK);
    private static final RawAnimation CHASE_LOOP =
            RawAnimation.begin().thenLoop(MoleRendererSupport.ANIM_CHASE);
    private static final RawAnimation MINING_LOOP =
            RawAnimation.begin().thenLoop(MoleRendererSupport.ANIM_MINING);
    private static final RawAnimation CLIMB_LOOP =
            RawAnimation.begin().thenLoop(MoleRendererSupport.ANIM_CLIMB);
    private static final RawAnimation ATTACK_ONCE =
            RawAnimation.begin().thenPlay(MoleRendererSupport.ANIM_ATTACK);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.ZOMBIE;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "mole_main", 2, this::handleMainAnimation));
    }

    private PlayState handleMainAnimation(AnimationState<MoleZombieGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (!(entity instanceof Zombie zombie)) {
            return state.setAndContinue(IDLE_LOOP);
        }

        AnimationController<MoleZombieGeoAnimatable> controller = state.getController();
        boolean playingAttack = ATTACK_ONCE.equals(controller.getCurrentRawAnimation())
                && !controller.hasAnimationFinished()
                && controller.getAnimationState() != AnimationController.State.STOPPED;
        boolean mining = MoleRendererSupport.isMining(zombie);
        boolean meleeSwinging = MoleRendererSupport.isMeleeAttacking(zombie);
        boolean moving = MoleRendererSupport.isEffectivelyMoving(state.isMoving(), state.getLimbSwingAmount());

        MoleRendererSupport.AnimationAction action = MoleRendererSupport.resolveEffectiveAction(
                zombie.onClimbable(), mining, meleeSwinging, playingAttack, zombie.isAggressive(), moving);

        return switch (action) {
            case CLIMB -> state.setAndContinue(CLIMB_LOOP);
            case MINING -> state.setAndContinue(MINING_LOOP);
            case ATTACK_START -> {
                controller.forceAnimationReset();
                yield state.setAndContinue(ATTACK_ONCE);
            }
            case ATTACK_CONTINUE -> state.setAndContinue(ATTACK_ONCE);
            case CHASE -> state.setAndContinue(CHASE_LOOP);
            case WALK -> state.setAndContinue(WALK_LOOP);
            case IDLE -> state.setAndContinue(IDLE_LOOP);
        };
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
