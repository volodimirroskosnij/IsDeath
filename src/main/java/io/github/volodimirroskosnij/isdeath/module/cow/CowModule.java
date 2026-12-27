package io.github.volodimirroskosnij.isdeath.module.cow;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;

/**
 * Base contract for adult vanilla {@link Cow} modules (strictly excludes baby calves and Mooshrooms).
 */
public abstract class CowModule implements MobModule {

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.COW;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null
                && mob.getType() == EntityType.COW
                && mob instanceof Cow cow
                && !cow.isBaby();
    }
}
