package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatVictimRenderHelper;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatMath;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Shadow
    protected EntityModel<?> model;

    @Unique
    private float isdeath$savedShadowRadius = -1.0f;

    @Unique
    private boolean isdeath$renderingSplitHalf;

    @Unique
    private boolean isdeath$pushedGrabPose;

    @Inject(
            method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void isdeath$hideNameTagForHiddenMobs(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.hidesVisualPresence(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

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

        if (!this.isdeath$renderingSplitHalf) {
            Cat grabber = FreakCatVictimTracker.getClientGrabber(entity);
            if (grabber != null) {
                FreakCatPhase phase = FreakCatModule.getSyncedPhase(grabber);
                float progress = FreakCatModule.getSyncedPhaseProgress(grabber);
                if (FreakCatMath.isSplitHalvesActive(phase, progress)) {
                    isdeath$renderVictimSplitInTwoHalves(
                            entity, grabber, progress, entityYaw, partialTick, poseStack, bufferSource, packedLight);
                    ci.cancel();
                    return;
                }
                poseStack.pushPose();
                this.isdeath$pushedGrabPose = true;
                FreakCatVictimRenderHelper.applyGrabbedPose(
                        entity, grabber, phase, progress, partialTick, poseStack);
            }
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

        if (this instanceof CustomMobRendererHook hook) {
            boolean customRendered;
            try {
                customRendered = hook.isdeath$tryCustomRender(
                        entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            } catch (Throwable t) {
                isdeath$popGrabPose(poseStack);
                throw t;
            }
            if (customRendered) {
                isdeath$popGrabPose(poseStack);
                ci.cancel();
                return;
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
    private void isdeath$cleanupGrabPoseOnRenderReturn(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo ci
    ) {
        isdeath$popGrabPose(poseStack);
    }

    @Unique
    @SuppressWarnings("unchecked")
    private void isdeath$renderVictimSplitInTwoHalves(
            LivingEntity entity,
            Cat grabber,
            float progress,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        LivingEntityRenderer<LivingEntity, ?> self =
                (LivingEntityRenderer<LivingEntity, ?>) (Object) this;
        this.isdeath$renderingSplitHalf = true;
        try {
            isdeath$renderSingleHalf(
                    self, entity, grabber, progress, entityYaw, partialTick, poseStack, bufferSource, packedLight, true);
            isdeath$renderSingleHalf(
                    self, entity, grabber, progress, entityYaw, partialTick, poseStack, bufferSource, packedLight, false);
        } finally {
            this.isdeath$renderingSplitHalf = false;
        }
    }

    @Unique
    private void isdeath$renderSingleHalf(
            LivingEntityRenderer<LivingEntity, ?> self,
            LivingEntity entity,
            Cat grabber,
            float progress,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            boolean upperHalf
    ) {
        boolean usesCustomGeoRenderer = this instanceof CustomMobRendererHook
                && entity instanceof Mob mob
                && !(entity instanceof Cat)
                && ModuleRegistry.getActiveModule(mob) != null
                && !ModuleRegistry.getActiveModule(mob).getId().contains(".stub.");
        FreakCatVictimRenderHelper.PartVisibilitySnapshot snapshot = usesCustomGeoRenderer
                ? FreakCatVictimRenderHelper.PartVisibilitySnapshot.EMPTY
                : FreakCatVictimRenderHelper.hidePartsForSplitHalf(this.model, upperHalf);
        poseStack.pushPose();
        try {
            FreakCatVictimRenderHelper.applySplitHalfPose(
                    entity, grabber, progress, partialTick, poseStack, upperHalf, snapshot.hasDistinctHalfParts());
            self.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        } finally {
            poseStack.popPose();
            snapshot.restore();
        }
    }

    @Unique
    private void isdeath$popGrabPose(PoseStack poseStack) {
        if (this.isdeath$pushedGrabPose) {
            poseStack.popPose();
            this.isdeath$pushedGrabPose = false;
        }
    }

    @Unique
    private void isdeath$restoreShadowRadius() {
        if (this.isdeath$savedShadowRadius >= 0.0f) {
            ((EntityRendererAccessor) this).isdeath$setShadowRadius(this.isdeath$savedShadowRadius);
            this.isdeath$savedShadowRadius = -1.0f;
        }
    }
}
