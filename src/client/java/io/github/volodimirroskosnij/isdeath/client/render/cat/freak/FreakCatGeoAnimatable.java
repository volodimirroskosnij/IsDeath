package io.github.volodimirroskosnij.isdeath.client.render.cat.freak;

import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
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
 * GeckoLib 4 animatable driving the 5 sequential cutscene animations
 * ({@code rise -> approach -> flip -> rip -> return_normal}) for {@link FreakCatModule}.
 */
public final class FreakCatGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation RISE =
            RawAnimation.begin().thenPlayAndHold(FreakCatRendererSupport.ANIM_RISE);
    private static final RawAnimation APPROACH =
            RawAnimation.begin().thenPlayAndHold(FreakCatRendererSupport.ANIM_APPROACH);
    private static final RawAnimation FLIP =
            RawAnimation.begin().thenPlayAndHold(FreakCatRendererSupport.ANIM_FLIP);
    private static final RawAnimation RIP =
            RawAnimation.begin().thenPlayAndHold(FreakCatRendererSupport.ANIM_RIP);
    private static final RawAnimation RETURN_NORMAL =
            RawAnimation.begin().thenPlayAndHold(FreakCatRendererSupport.ANIM_RETURN_NORMAL);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.CAT;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "cutscene", 3, this::cutscenePredicate));
    }

    private PlayState cutscenePredicate(AnimationState<FreakCatGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        FreakCatPhase phase = FreakCatModule.getSyncedPhase(entity);
        return switch (phase) {
            case RISING -> state.setAndContinue(RISE);
            case APPROACHING -> state.setAndContinue(APPROACH);
            case FLIPPING -> state.setAndContinue(FLIP);
            case RIPPING -> state.setAndContinue(RIP);
            case RETURNING, DISGUISED -> state.setAndContinue(RETURN_NORMAL);
        };
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
