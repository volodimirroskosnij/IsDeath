package io.github.volodimirroskosnij.isdeath.module.sheep;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import java.util.Objects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Sheep;

/**
 * Base class for adult Sheep modules ({@link EntityType#SHEEP} only, excluding baby lambs).
 */
public abstract class SheepModule implements MobModule {

    private final String id;

    protected SheepModule(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.SHEEP;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null
                && mob.getType() == EntityType.SHEEP
                && mob instanceof Sheep sheep
                && !sheep.isBaby();
    }
}
