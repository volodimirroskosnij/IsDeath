package io.github.volodimirroskosnij.isdeath.module.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.module.camel.CamelModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Kamikaze Camel module ({@code kamikaze}):
 * completely replaces vanilla camel Brain & interactions, sleeps until a Survival/Adventure player
 * enters 20m line of sight, leaps ballistically toward the player, has 1 HP with full immunity
 * except player attacks/projectiles (including 0-damage snowballs and eggs) and /kill/void,
 * and detonates with 5x TNT while sleeping or 10x End Crystals when active.
 */
public final class KamikazeModule extends CamelModule {

    public static final String ID = "kamikaze";

    public KamikazeModule() {
        super(ID);
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        if (mob instanceof Camel camel) {
            KamikazeController.onAttach(camel, state, initialSpawn);
        }
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Camel camel) {
            KamikazeController.tick(camel, state);
        }
    }

    @Override
    public boolean overridesVanillaBrain(Mob mob) {
        return true;
    }

    @Override
    public boolean blocksPlayerInteraction(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsWaterStandUp(Mob mob) {
        return KamikazeController.isSleeping(mob);
    }

    @Override
    public boolean overridesRefuseToMove(Mob mob) {
        return KamikazeController.isLeaping(mob);
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToFireAndLava(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToPowderSnowFreezeAndSlow(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToDrowning(Mob mob) {
        return true;
    }

    @Override
    public boolean ignoresExplosionKnockback(Mob mob) {
        return true;
    }

    @Override
    public boolean canPickUpOrEquipItem(Mob mob, ItemStack stack) {
        return false;
    }

    @Override
    public boolean onStartRidingVehicle(Mob mob, Entity vehicle) {
        return false;
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        if (mob instanceof Camel camel) {
            return KamikazeController.handleHurt(camel, source, amount);
        }
        return null;
    }
}
