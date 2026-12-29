package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Projectile.class)
public abstract class ProjectileMixin {

    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
    private void isdeath$passThroughIntangibleMobs(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (target instanceof Mob mob) {
            MobModule module = ModuleRegistry.getActiveModule(mob);
            if (module != null && module.passesThroughProjectiles(mob)) {
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true)
    private void isdeath$vanishPhantomSilentlyOnProjectileHit(HitResult hitResult, CallbackInfo ci) {
        Projectile self = (Projectile) (Object) this;
        if (!self.level().isClientSide
                && hitResult instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof Mob mob
                && PhantomChickenManager.isPhantom(mob)) {
            PhantomChickenManager.vanishPhantom(mob);
            ci.cancel();
        }
    }
}
