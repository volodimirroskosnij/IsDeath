package io.github.volodimirroskosnij.isdeath.module.camel;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Shared base for modules targeting adult {@link EntityType#CAMEL}.
 */
public abstract class CamelModule implements MobModule {

    private final String id;

    protected CamelModule(String id) {
        this.id = id;
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null && mob.getType() == EntityType.CAMEL && !mob.isBaby();
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.CAMEL;
    }
}
