package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerMixin {

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void isdeath$vanishPhantomOnMeleeAttack(Entity target, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide
                && target instanceof Mob mob
                && PhantomChickenManager.isPhantom(mob)) {
            PhantomChickenManager.vanishPhantom(mob);
            ci.cancel();
        }
    }

    @ModifyVariable(method = "hurt", at = @At("HEAD"), argsOnly = true)
    private float isdeath$adjustIncomingMobMeleeDamage(float amount, DamageSource source) {
        if (source.getEntity() instanceof Mob attacker) {
            MobModule module = ModuleRegistry.getActiveModule(attacker);
            if (module != null) {
                return module.adjustMeleeDamageToPlayer(attacker, (Player) (Object) this, source, amount);
            }
        }
        return amount;
    }
}
