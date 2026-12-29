package io.github.volodimirroskosnij.isdeath.module.chicken;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;

/**
 * Base class for all adult Chicken ({@code minecraft:chicken}) modules.
 */
public abstract class ChickenModule implements MobModule {

    private final String id;

    protected ChickenModule(String id) {
        this.id = id;
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob instanceof Chicken chicken
                && mob.getType() == EntityType.CHICKEN
                && !chicken.isBaby();
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.CHICKEN;
    }
}
