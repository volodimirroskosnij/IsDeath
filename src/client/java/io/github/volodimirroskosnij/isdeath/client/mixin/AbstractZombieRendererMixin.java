package io.github.volodimirroskosnij.isdeath.client.mixin;

import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport;
import net.minecraft.client.renderer.entity.AbstractZombieRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractZombieRenderer.class)
public abstract class AbstractZombieRendererMixin {

    @Inject(
            method = "getTextureLocation(Lnet/minecraft/world/entity/monster/Zombie;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void isdeath$useMoleTexture(Zombie zombie, CallbackInfoReturnable<ResourceLocation> cir) {
        if (MoleRendererSupport.isMole(zombie)) {
            cir.setReturnValue(MoleRendererSupport.getTextureForUuid(zombie.getUUID()));
        }
    }
}
