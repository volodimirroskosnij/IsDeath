package io.github.volodimirroskosnij.isdeath.module.creeper;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;

/**
 * Base class for all Creeper ({@code minecraft:creeper}) modules.
 */
public abstract class CreeperModule implements MobModule {

    private final String id;

    protected CreeperModule(String id) {
        this.id = id;
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob instanceof Creeper && mob.getType() == EntityType.CREEPER;
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.CREEPER;
    }
}
