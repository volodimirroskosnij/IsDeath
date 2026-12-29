package io.github.volodimirroskosnij.isdeath.module.spider;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.CaveSpider;

/**
 * Base class for all Cave Spider ({@code minecraft:cave_spider}) modules.
 */
public abstract class CaveSpiderModule implements MobModule {

    private final String id;

    protected CaveSpiderModule(String id) {
        this.id = id;
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob instanceof CaveSpider && mob.getType() == EntityType.CAVE_SPIDER;
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.CAVE_SPIDER;
    }
}
