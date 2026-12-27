package io.github.volodimirroskosnij.isdeath.module.bee;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.util.HoverRandomPos;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Base class and shared fluid-avoidance utilities for adult Bee modules ({@link EntityType#BEE}).
 */
public abstract class BeeModule implements MobModule {

    private final String id;

    protected BeeModule(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.BEE;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null && mob.getType() == EntityType.BEE && mob instanceof Bee bee && !bee.isBaby();
    }

    /**
     * Marks all fluid and powder-snow path types as strictly impassable for bee navigation.
     */
    public static void applyLiquidAvoidanceMaluses(Mob mob) {
        mob.setPathfindingMalus(BlockPathTypes.WATER, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.WATER_BORDER, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.LAVA, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.POWDER_SNOW, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_POWDER_SNOW, -1.0f);
    }

    /**
     * Returns {@code true} if the block position contains any fluid (water/lava) or powder snow.
     */
    public static boolean isFluidHazardAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        return !state.getFluidState().isEmpty() || state.is(Blocks.POWDER_SNOW);
    }

    /**
     * Returns {@code true} if the given world coordinates are inside or directly skimming a fluid hazard.
     */
    public static boolean isPositionNearFluid(Level level, double x, double y, double z) {
        int bx = Mth.floor(x);
        int by = Mth.floor(y);
        int bz = Mth.floor(z);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, by, bz);
        if (isFluidHazardAt(level, cursor)) {
            return true;
        }
        int belowY = Mth.floor(y - 0.65);
        if (belowY == by) {
            return false;
        }
        cursor.setY(belowY);
        return isFluidHazardAt(level, cursor);
    }

    /**
     * Returns {@code true} when an entity is currently in water, bubble columns, lava, or powder snow.
     */
    public static boolean isEntityInFluidHazard(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.isInWaterOrBubble() || entity.isInLava() || entity.isInPowderSnow) {
            return true;
        }
        Level level = entity.level();
        return isFluidHazardAt(level, entity.blockPosition());
    }

    /**
     * Immediately boosts a bee upward out of water, lava, or powder snow if pushed or spawned into one.
     */
    public static boolean escapeFluidHazardIfSubmerged(Bee bee) {
        if (!isEntityInFluidHazard(bee)) {
            return false;
        }
        bee.getNavigation().stop();
        Vec3 vel = bee.getDeltaMovement();
        bee.setDeltaMovement(vel.x * 0.5, Math.max(vel.y, 0.38), vel.z * 0.5);
        bee.hasImpulse = true;
        return true;
    }

    /**
     * Samples a dry aerial wander point around the bee that avoids fluids and powder snow.
     */
    @Nullable
    public static Vec3 findDryHoverPos(Bee bee, int horizontalRange, int verticalRange) {
        Vec3 view = bee.getViewVector(0.0f);
        for (int attempt = 0; attempt < 6; attempt++) {
            Vec3 pos = HoverRandomPos.getPos(
                    bee,
                    horizontalRange,
                    verticalRange,
                    view.x,
                    view.z,
                    (float) (Math.PI / 2.0),
                    3,
                    1
            );
            if (pos != null && !isPositionNearFluid(bee.level(), pos.x, pos.y, pos.z)) {
                return pos;
            }
        }
        return null;
    }
}
