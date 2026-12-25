package io.github.volodimirroskosnij.isdeath.client.mixin;

import io.github.volodimirroskosnij.isdeath.client.IsDeathClient;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleHeadlampLayer;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.ZombieModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ZombieRenderer.class)
public abstract class ZombieRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private ZombieModel<Zombie> isdeath$moleModel;

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Inject(
            method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;"
                    + "Lnet/minecraft/client/model/geom/ModelLayerLocation;"
                    + "Lnet/minecraft/client/model/geom/ModelLayerLocation;"
                    + "Lnet/minecraft/client/model/geom/ModelLayerLocation;)V",
            at = @At("TAIL")
    )
    private void isdeath$initMoleModelAndGlowLayer(
            EntityRendererProvider.Context context,
            ModelLayerLocation layer,
            ModelLayerLocation innerArmor,
            ModelLayerLocation outerArmor,
            CallbackInfo ci
    ) {
        if (((Object) this).getClass() == ZombieRenderer.class) {
            this.isdeath$moleModel = new ZombieModel<>(context.bakeLayer(IsDeathClient.MOLE_MODEL_LAYER));
            ((LivingEntityRendererAccessor) this).isdeath$addLayer(
                    new MoleHeadlampLayer((ZombieRenderer) (Object) this));
        }
    }

    @Override
    @Nullable
    public EntityModel<?> isdeath$getReplacementModel(LivingEntity entity) {
        if (this.isdeath$moleModel != null && entity instanceof Zombie zombie && MoleRendererSupport.isMole(zombie)) {
            return this.isdeath$moleModel;
        }
        return null;
    }
}
