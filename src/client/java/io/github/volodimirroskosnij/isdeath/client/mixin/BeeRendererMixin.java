package io.github.volodimirroskosnij.isdeath.client.mixin;

import io.github.volodimirroskosnij.isdeath.client.render.bee.PufikCargoChestLayer;
import io.github.volodimirroskosnij.isdeath.client.render.bee.PufikSaddleLayer;
import net.minecraft.client.model.BeeModel;
import net.minecraft.client.renderer.entity.BeeRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.entity.animal.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the 3D saddle render layer on vanilla {@link BeeRenderer} for saddled Pufik Bees.
 */
@Mixin(BeeRenderer.class)
public abstract class BeeRendererMixin extends MobRenderer<Bee, BeeModel<Bee>> {

    protected BeeRendererMixin(EntityRendererProvider.Context context, BeeModel<Bee> model, float shadowRadius) {
        super(context, model, shadowRadius);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$addPufikSaddleLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.addLayer(new PufikSaddleLayer(this));
        this.addLayer(new PufikCargoChestLayer(this));
    }
}
