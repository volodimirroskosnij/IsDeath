package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Unique
    private float isdeath$savedShadowRadius = -1.0f;

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FF"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void isdeath$dispatchCustomRendererOrShadowOnRenderHead(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo ci
    ) {
        isdeath$restoreShadowRadius();
        if (this instanceof CustomMobRendererHook hook
                && hook.isdeath$tryCustomRender(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight)) {
            ci.cancel();
            return;
        }
        if (entity instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                float shadowScale = module.getShadowScale(mob);
                if (shadowScale != 1.0f) {
                    EntityRendererAccessor accessor = (EntityRendererAccessor) this;
                    this.isdeath$savedShadowRadius = accessor.isdeath$getShadowRadius();
                    accessor.isdeath$setShadowRadius(this.isdeath$savedShadowRadius * shadowScale);
                }
            }
        }
    }

    @Inject(
            method = "scale(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            at = @At("TAIL")
    )
    private void isdeath$applyModuleVisualScale(
            LivingEntity entity,
            PoseStack poseStack,
            float partialTick,
            CallbackInfo ci
    ) {
        if (entity instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null) {
                float w = module.getWidthScale(mob);
                float h = module.getHeightScale(mob);
                if (w != 1.0f || h != 1.0f) {
                    poseStack.scale(w, h, w);
                }
            }
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FF"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN")
    )
    private void isdeath$restoreShadowOnRenderReturn(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo ci
    ) {
        isdeath$restoreShadowRadius();
    }

    @Unique
    private void isdeath$restoreShadowRadius() {
        if (this.isdeath$savedShadowRadius >= 0.0f) {
            ((EntityRendererAccessor) this).isdeath$setShadowRadius(this.isdeath$savedShadowRadius);
            this.isdeath$savedShadowRadius = -1.0f;
        }
    }
}
