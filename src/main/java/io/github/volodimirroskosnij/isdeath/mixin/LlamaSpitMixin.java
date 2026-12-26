package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Delegates {@link LlamaSpit} tick trails, lifetime capping, and entity impacts to the firing Llama's
 * active {@link MobModule} with per-projectile owner/module caching (zero per-tick UUID lookups).
 */
@Mixin(LlamaSpit.class)
public abstract class LlamaSpitMixin {

    @Unique
    @Nullable
    private transient Mob isdeath$cachedOwner;

    @Unique
    @Nullable
    private transient MobModule isdeath$cachedOwnerModule;

    @Unique
    private transient boolean isdeath$ownerResolved;

    @Unique
    @Nullable
    private MobModule isdeath$resolveOwnerModule(LlamaSpit self) {
        if (!this.isdeath$ownerResolved) {
            Entity owner = self.getOwner();
            if (owner != null) {
                this.isdeath$ownerResolved = true;
                if (owner instanceof Mob mob) {
                    this.isdeath$cachedOwner = mob;
                    this.isdeath$cachedOwnerModule = ModuleRegistry.getActiveModule(mob);
                }
            } else if (!self.level().isClientSide || self.tickCount >= 2) {
                // On server owner is always known immediately; on client allow 2 ticks for owner sync
                this.isdeath$ownerResolved = true;
            }
        }
        return this.isdeath$cachedOwnerModule;
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true)
    private void isdeath$handleCustomLlamaSpitHit(EntityHitResult hitResult, CallbackInfo ci) {
        LlamaSpit self = (LlamaSpit) (Object) this;
        MobModule module = isdeath$resolveOwnerModule(self);
        if (module != null && this.isdeath$cachedOwner != null
                && module.onLlamaSpitHitEntity(this.isdeath$cachedOwner, self, hitResult.getEntity())) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void isdeath$handleCustomLlamaSpitTick(CallbackInfo ci) {
        LlamaSpit self = (LlamaSpit) (Object) this;
        if (!self.isAlive()) {
            return;
        }
        MobModule module = isdeath$resolveOwnerModule(self);
        if (module != null && this.isdeath$cachedOwner != null) {
            module.onLlamaSpitTick(this.isdeath$cachedOwner, self);
        }
    }
}
