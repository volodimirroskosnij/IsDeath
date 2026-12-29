package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatGeoRenderer;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.CatRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Switches {@code freak_cat} rendering seamlessly from vanilla {@link CatRenderer} (while disguised)
 * to {@link FreakCatGeoRenderer} (during the 4-phase rising/grabbing/ripping/returning cutscene).
 */
@Mixin(CatRenderer.class)
public abstract class CatRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private FreakCatGeoRenderer isdeath$freakCatRenderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initFreakCatRenderer(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.isdeath$freakCatRenderer = new FreakCatGeoRenderer(context);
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
        if (!(entity instanceof Cat cat)) {
            return false;
        }
        MobModule visual = ModuleRegistry.getVisualModule(cat);
        if (!(visual instanceof FreakCatModule) || !FreakCatModule.isInCutscene(cat)) {
            return false;
        }
        if (this.isdeath$freakCatRenderer == null) {
            return false;
        }
        this.isdeath$freakCatRenderer.render(cat, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        return true;
    }
}
