package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Shadow
    protected EntityModel<LivingEntity> model;

    @Unique
    @Nullable
    private EntityModel<LivingEntity> isdeath$savedVanillaModel;

    @SuppressWarnings("unchecked")
    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FF"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void isdeath$swapCustomModelOnRenderHead(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo ci
    ) {
        if (this.isdeath$savedVanillaModel != null) {
            this.model = this.isdeath$savedVanillaModel;
            this.isdeath$savedVanillaModel = null;
        }
        if (!(this instanceof CustomMobRendererHook hook)) {
            return;
        }
        if (hook.isdeath$tryCustomRender(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight)) {
            ci.cancel();
            return;
        }
        EntityModel<?> replacement = hook.isdeath$getReplacementModel(entity);
        if (replacement != null) {
            this.isdeath$savedVanillaModel = this.model;
            this.model = (EntityModel<LivingEntity>) replacement;
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FF"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN")
    )
    private void isdeath$restoreVanillaModelOnRenderReturn(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo ci
    ) {
        if (this.isdeath$savedVanillaModel != null) {
            this.model = this.isdeath$savedVanillaModel;
            this.isdeath$savedVanillaModel = null;
        }
    }
}
