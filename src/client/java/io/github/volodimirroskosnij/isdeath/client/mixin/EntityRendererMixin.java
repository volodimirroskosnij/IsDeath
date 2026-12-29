package io.github.volodimirroskosnij.isdeath.client.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {

    @Shadow
    @Final
    protected EntityRenderDispatcher entityRenderDispatcher;

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void isdeath$skipRenderForHiddenMobs(
            Entity entity,
            Frustum camera,
            double camX,
            double camY,
            double camZ,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (entity instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.hidesVisualPresence(mob)
                    && !this.entityRenderDispatcher.shouldRenderHitBoxes()) {
                cir.setReturnValue(false);
            }
        }
    }
}
