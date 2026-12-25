package io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.camel.Camel;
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
 * GeckoLib 4 replaced-entity animatable driving the 3 Kamikaze Camel animations:
 * {@code sleep}, {@code anger}, and {@code flight}.
 */
public final class KamikazeCamelGeoAnimatable implements GeoReplacedEntity {

    private static final RawAnimation SLEEP_LOOP =
            RawAnimation.begin().thenLoop(KamikazeRendererSupport.ANIM_SLEEP);
    private static final RawAnimation ANGER_INTO_FLIGHT =
            RawAnimation.begin()
                    .thenPlay(KamikazeRendererSupport.ANIM_ANGER)
                    .thenLoop(KamikazeRendererSupport.ANIM_FLIGHT);
    private static final RawAnimation ANGER_LOOP =
            RawAnimation.begin().thenLoop(KamikazeRendererSupport.ANIM_ANGER);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.CAMEL;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "kamikaze_main", 3, this::handleMainAnimation));
    }

    private PlayState handleMainAnimation(AnimationState<KamikazeCamelGeoAnimatable> state) {
        Entity entity = state.getData(DataTickets.ENTITY);
        if (!(entity instanceof Camel camel)) {
            return state.setAndContinue(SLEEP_LOOP);
        }
        return switch (KamikazeRendererSupport.resolveVisualState(camel)) {
            case SLEEP -> state.setAndContinue(SLEEP_LOOP);
            case FLIGHT -> state.setAndContinue(ANGER_INTO_FLIGHT);
            case ANGER -> state.setAndContinue(ANGER_LOOP);
        };
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
