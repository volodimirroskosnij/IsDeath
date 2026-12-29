package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.jetbrains.annotations.Nullable;

/**
 * Custom wall-climbing ground navigation for {@code minmin} micro-spiders fixing two vanilla bugs:
 * <ol>
 *   <li>Vanilla {@link WalkNodeEvaluator} marks {@link Blocks#COBWEB} as {@link BlockPathTypes#BLOCKED}
 *       because cobweb has {@code forceSolidOn()}, trapping spiders inside cobwebs when pathing.
 *       Here cobwebs are explicitly treated as walkable/open so spiders glide freely through them.</li>
 *   <li>Vanilla {@code WallClimberNavigation} steers toward block corners {@code (x, y, z)} while checking
 *       {@code closerToCenterThan(pos, mob.getBbWidth())} and never clears {@code pathToPosition} on
 *       {@link #stop()}, which permanently pins a {@code 0.07}-wide spider to block corners.</li>
 * </ol>
 */
final class MinminWallClimberNavigation extends GroundPathNavigation {

    private static final double MIN_CLIMB_ARRIVAL_RADIUS = 0.85;

    @Nullable
    private BlockPos climbTarget;

    MinminWallClimberNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new MinminWalkNodeEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    @Override
    @Nullable
    public Path createPath(BlockPos pos, int accuracy) {
        this.climbTarget = pos;
        return super.createPath(pos, accuracy);
    }

    @Override
    @Nullable
    public Path createPath(Entity entity, int accuracy) {
        this.climbTarget = entity.blockPosition();
        return super.createPath(entity, accuracy);
    }

    @Override
    public boolean moveTo(Entity entity, double speed) {
        Path path = createPath(entity, 0);
        if (path != null) {
            return moveTo(path, speed);
        }
        this.climbTarget = entity.blockPosition();
        this.speedModifier = speed;
        return true;
    }

    @Override
    public void stop() {
        this.climbTarget = null;
        super.stop();
    }

    @Override
    public void tick() {
        if (!isDone()) {
            super.tick();
            return;
        }
        if (this.climbTarget != null) {
            double arrivalRadius = Math.max(MIN_CLIMB_ARRIVAL_RADIUS, this.mob.getBbWidth());
            if (this.climbTarget.closerToCenterThan(this.mob.position(), arrivalRadius)
                    || (this.mob.getY() > this.climbTarget.getY()
                    && BlockPos.containing(this.climbTarget.getX(), this.mob.getY(), this.climbTarget.getZ())
                    .closerToCenterThan(this.mob.position(), arrivalRadius))) {
                this.climbTarget = null;
            } else {
                this.mob.getMoveControl().setWantedPosition(
                        this.climbTarget.getX() + 0.5,
                        this.climbTarget.getY(),
                        this.climbTarget.getZ() + 0.5,
                        this.speedModifier
                );
            }
        }
    }

    private static final class MinminWalkNodeEvaluator extends WalkNodeEvaluator {

        private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();

        @Override
        public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z) {
            this.scratch.set(x, y, z);
            if (level.getBlockState(this.scratch).is(Blocks.COBWEB)) {
                this.scratch.set(x, y - 1, z);
                BlockPathTypes below = getBlockPathTypeRaw(level, this.scratch);
                if (below == BlockPathTypes.WATER || below == BlockPathTypes.LAVA) {
                    return below;
                }
                // Spiders crawl freely in 3D inside any cobweb (floor, stacked, or hanging in mid-air!)
                return BlockPathTypes.WALKABLE;
            }
            if (level.getBlockState(this.scratch).isAir()) {
                this.scratch.set(x, y - 1, z);
                if (level.getBlockState(this.scratch).is(Blocks.COBWEB)) {
                    return BlockPathTypes.OPEN;
                }
            }
            return super.getBlockPathType(level, x, y, z);
        }
    }
}
