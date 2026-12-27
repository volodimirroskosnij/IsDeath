package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * Custom ground navigation for the Sacred Cow allowing her to pathfind smoothly across
 * any liquid surface (water, lava, rivers, oceans, and modded fluids) at any depth.
 */
public final class SacredLiquidPathNavigation extends GroundPathNavigation {

    public SacredLiquidPathNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new SacredLiquidWalkNodeEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        this.nodeEvaluator.setCanFloat(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    @Override
    protected boolean hasValidPathType(BlockPathTypes pathType) {
        if (pathType == BlockPathTypes.WATER
                || pathType == BlockPathTypes.WATER_BORDER
                || pathType == BlockPathTypes.LAVA
                || pathType == BlockPathTypes.DAMAGE_FIRE
                || pathType == BlockPathTypes.DANGER_FIRE) {
            return true;
        }
        return super.hasValidPathType(pathType);
    }

    @Override
    public boolean isStableDestination(BlockPos pos) {
        if (!this.level.getFluidState(pos).isEmpty() && this.level.getFluidState(pos.above()).isEmpty()) {
            return true;
        }
        if (!this.level.getFluidState(pos.below()).isEmpty() && this.level.getFluidState(pos).isEmpty()) {
            return true;
        }
        return super.isStableDestination(pos);
    }

    private static final class SacredLiquidWalkNodeEvaluator extends WalkNodeEvaluator {

        @Override
        protected double getFloorLevel(BlockPos pos) {
            FluidState atPos = this.level.getFluidState(pos);
            if (!atPos.isEmpty()) {
                return pos.getY() + Math.max(0.5, atPos.getAmount() / 9.0);
            }
            FluidState below = this.level.getFluidState(pos.below());
            if (!below.isEmpty()) {
                return pos.getY() - 1.0 + Math.max(0.5, below.getAmount() / 9.0);
            }
            return super.getFloorLevel(pos);
        }
    }
}
