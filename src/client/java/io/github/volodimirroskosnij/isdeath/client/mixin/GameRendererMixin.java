package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatCameraHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tilts the player's camera sideways ({@code 0° -> 90°}) in sync with the {@code freak_cat}
 * sideways flip and ripping cutscene. Applied directly to the world view {@link PoseStack}
 * right after {@link Camera#setup} (before pitch/yaw, inverse view rotation, and frustum
 * culling so Sodium and vanilla culling stay aligned) and mirrored onto the first-person hand.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    @Final
    Minecraft minecraft;

    @Inject(
            method = "renderLevel(FJLcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;"
                            + "Lnet/minecraft/world/entity/Entity;ZZF)V",
                    shift = At.Shift.AFTER
            )
    )
    private void isdeath$applyFreakCatWorldCameraRoll(
            float partialTicks,
            long finishTimeNano,
            PoseStack poseStack,
            CallbackInfo ci
    ) {
        isdeath$applyFreakCatRoll(poseStack, partialTicks);
    }

    @Inject(
            method = "renderItemInHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt("
                            + "Lcom/mojang/blaze3d/vertex/PoseStack;F)V"
            )
    )
    private void isdeath$applyFreakCatHandCameraRoll(
            PoseStack poseStack,
            Camera camera,
            float partialTicks,
            CallbackInfo ci
    ) {
        isdeath$applyFreakCatRoll(poseStack, partialTicks);
    }

    @Unique
    private void isdeath$applyFreakCatRoll(PoseStack poseStack, float partialTicks) {
        float rollDeg = FreakCatCameraHelper.resolveCameraRollDeg(
                this.minecraft.getCameraEntity(), partialTicks);
        if (Math.abs(rollDeg) > 1.0e-4f) {
            // Victim's head tilts to their left (-X in cat space), so the world rotates clockwise on screen (-Z).
            poseStack.mulPose(Axis.ZN.rotationDegrees(rollDeg));
        }
    }
}
