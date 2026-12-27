package io.github.volodimirroskosnij.isdeath.module.cat;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import java.util.Objects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;

/**
 * Base class for adult Cat modules ({@link EntityType#CAT} only, excluding baby kittens).
 */
public abstract class CatModule implements MobModule {

    private final String id;

    protected CatModule(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.CAT;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null
                && mob.getType() == EntityType.CAT
                && mob instanceof Cat cat
                && !cat.isBaby();
    }
}
