package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Player.class)
public abstract class PlayerMixin {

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
