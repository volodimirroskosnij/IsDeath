package io.github.volodimirroskosnij.isdeath.module.zombie;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Shared base for modules targeting plain adult {@link EntityType#ZOMBIE}.
 */
public abstract class ZombieModule implements MobModule {

    private final String id;

    protected ZombieModule(String id) {
        this.id = id;
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null && mob.getType() == EntityType.ZOMBIE && !mob.isBaby();
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.ZOMBIE;
    }
}
