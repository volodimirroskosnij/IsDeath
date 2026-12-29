package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetChickenGeoRenderer;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ChickenRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Chicken;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatches world {@code magnet} Chickens (and phantom illusions of Magnet Chickens) from
 * vanilla {@link ChickenRenderer} to {@link MagnetChickenGeoRenderer} at {@code 0.5x} scale.
 */
@Mixin(ChickenRenderer.class)
public abstract class ChickenRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private MagnetChickenGeoRenderer isdeath$magnetChickenRenderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initMagnetChickenRenderer(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.isdeath$magnetChickenRenderer = new MagnetChickenGeoRenderer(context);
    }

    @Override
    public boolean isdeath$tryCustomRender(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        if (!(entity instanceof Chicken chicken)) {
            return false;
        }
        MobModule visual = ModuleRegistry.getVisualModule(chicken);
        if (!(visual instanceof MagnetChickenModule) || this.isdeath$magnetChickenRenderer == null) {
            return false;
        }
        this.isdeath$magnetChickenRenderer.render(
                chicken, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        return true;
    }
}
