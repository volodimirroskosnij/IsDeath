package io.github.volodimirroskosnij.isdeath.client.mixin;

import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetClientState;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts empty-handed {@code Shift + Right-Click} while looking up ({@code pitch <= -45°})
 * when wearing a {@code magnet} Chicken on the head so dismounting works reliably even in open sky.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Shadow
    @Nullable
    public LocalPlayer player;

    @Shadow
    private int rightClickDelay;

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void isdeath$dismountMagnetChickenOnLookUpRightClick(CallbackInfo ci) {
        LocalPlayer localPlayer = this.player;
        if (localPlayer == null
                || !localPlayer.isShiftKeyDown()
                || !localPlayer.getMainHandItem().isEmpty()
                || !MagnetChickenMath.isLookingUpForDismount(localPlayer.getXRot())
                || !MagnetClientState.hasLocalPlayerHeadMagnet(localPlayer)) {
            return;
        }
        if (ClientPlayNetworking.canSend(IsDeathNetworking.MAGNET_DISMOUNT_CHANNEL)) {
            ClientPlayNetworking.send(IsDeathNetworking.MAGNET_DISMOUNT_CHANNEL, PacketByteBufs.empty());
            localPlayer.swing(InteractionHand.MAIN_HAND);
            this.rightClickDelay = 4;
            ci.cancel();
        }
    }
}
