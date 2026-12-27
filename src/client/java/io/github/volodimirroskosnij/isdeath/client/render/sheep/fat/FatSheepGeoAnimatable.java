package io.github.volodimirroskosnij.isdeath.client.render.sheep.fat;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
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
 * GeckoLib 4 replaced-entity animatable for Fat Sheep ("Жирич") with 2 disjoint controllers:
 * <ol>
 *   <li>{@code fat_sheep_move} — {@code idle} / {@code walk} / {@code immobile} / {@code starve}
 *       (body, wool_coat, 4 legs)</li>
 *   <li>{@code fat_sheep_action} — {@code head_idle} / {@code eat} (head only)</li>
 * </ol>
 */
public final class FatSheepGeoAnimatable implements GeoReplacedEntity {

    public static final String MOVE_CONTROLLER_NAME = "fat_sheep_move";
    public static final String ACTION_CONTROLLER_NAME = "fat_sheep_action";

    private static final RawAnimation IDLE_LOOP =
            RawAnimation.begin().thenLoop(FatSheepRendererSupport.ANIM_IDLE);
    private static final RawAnimation WALK_LOOP =
            RawAnimation.begin().thenLoop(FatSheepRendererSupport.ANIM_WALK);
    private static final RawAnimation IMMOBILE_LOOP =
            RawAnimation.begin().thenLoop(FatSheepRendererSupport.ANIM_IMMOBILE);
    private static final RawAnimation STARVE_LOOP =
            RawAnimation.begin().thenLoop(FatSheepRendererSupport.ANIM_STARVE);
    private static final RawAnimation HEAD_IDLE_LOOP =
            RawAnimation.begin().thenLoop(FatSheepRendererSupport.ANIM_HEAD_IDLE);
    private static final RawAnimation EAT_LOOP =
            RawAnimation.begin().thenLoop(FatSheepRendererSupport.ANIM_EAT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.SHEEP;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, MOVE_CONTROLLER_NAME, 3, this::handleMoveAnimation));
        controllers.add(new AnimationController<>(this, ACTION_CONTROLLER_NAME, 1, this::handleActionAnimation));
    }

    public boolean isEatAnimationPlaying(long instanceId) {
        AnimationController<?> controller = this.cache.getManagerForId(instanceId)
                .getAnimationControllers()
                .get(ACTION_CONTROLLER_NAME);
        return controller != null
                && EAT_LOOP.equals(controller.getCurrentRawAnimation())
                && controller.getAnimationState() != AnimationController.State.STOPPED;
    }

    private PlayState handleMoveAnimation(AnimationState<FatSheepGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        boolean immobile = false;
        boolean starving = false;
        if (entity instanceof IsDeathMobData data) {
            byte flags = data.isdeath$getActionFlags();
            immobile = (flags & FatSheepModule.ACTION_FLAG_IMMOBILE) != 0
                    || FatSheepGrowthMath.isImmobile(data.isdeath$getModuleInt());
            starving = (flags & FatSheepModule.ACTION_FLAG_STARVING) != 0;
        }
        FatSheepRendererSupport.LocomotionState loco = FatSheepRendererSupport.resolveLocomotion(
                immobile, starving, state.isMoving(), state.getLimbSwingAmount());
        return switch (loco) {
            case STARVE -> state.setAndContinue(STARVE_LOOP);
            case IMMOBILE -> state.setAndContinue(IMMOBILE_LOOP);
            case WALK -> state.setAndContinue(WALK_LOOP);
            case IDLE -> state.setAndContinue(IDLE_LOOP);
        };
    }

    private PlayState handleActionAnimation(AnimationState<FatSheepGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (entity instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & FatSheepModule.ACTION_FLAG_EATING) != 0) {
            return state.setAndContinue(EAT_LOOP);
        }
        return state.setAndContinue(HEAD_IDLE_LOOP);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
