package io.github.volodimirroskosnij.isdeath.module.chicken.phantom;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.chicken.ChickenModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;
import org.jetbrains.annotations.Nullable;

/**
 * Phantom Chicken ({@code phantom}) module: visually and behaviorally a normal adult chicken,
 * while alive turns all eligible animals (vanilla and modular {@code Animal}, {@code WaterAnimal},
 * and {@code Bat}) within 100 blocks into silent instant-vanishing phantoms bound to her UUID.
 */
public final class PhantomChickenModule extends ChickenModule {

    public static final String ID = "phantom";

    public PhantomChickenModule() {
        super(ID);
    }

    public static boolean isPhantomChicken(@Nullable Entity entity) {
        return entity instanceof Chicken chicken
                && chicken instanceof IsDeathMobData data
                && ID.equals(data.isdeath$getModuleId())
                && !chicken.isBaby();
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        if (mob instanceof Chicken chicken) {
            PhantomChickenController.onAttach(chicken, state, initialSpawn);
        }
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Chicken chicken) {
            PhantomChickenController.tick(chicken, state);
        }
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        if (mob instanceof Chicken chicken) {
            PhantomChickenController.onCleanup(chicken, state);
        }
    }

    @Override
    public void onPermanentRemoval(Mob mob, CompoundTag state, @Nullable DamageSource deathSource) {
        if (mob instanceof Chicken chicken) {
            PhantomChickenController.onPermanentRemoval(chicken, state, deathSource);
        }
    }

    @Override
    public boolean isProtectedFromPhantomization(Mob mob) {
        return true;
    }
}
