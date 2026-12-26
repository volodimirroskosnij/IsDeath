package io.github.volodimirroskosnij.isdeath.module.bee.tiny;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Hive-anchored patrol, hive return for swarm replenishment (up to 25), and cohesive homeless
 * pack roaming for {@link TinyBeeModule}, strictly avoiding fluids.
 */
public final class TinyBeeWanderGoal extends Goal {

    private static final double PACK_COHESION_PULL_DIST_SQR = 49.0;

    private final Bee bee;
    private final double speedModifier;
    private int decisionCooldown;
    @Nullable
    private Vec3 wanderTarget;
    private int travelTicksLeft;

    public TinyBeeWanderGoal(Bee bee, double speedModifier) {
        this.bee = bee;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (this.bee.getTarget() != null) {
            return false;
        }
        if (this.decisionCooldown > 0) {
            this.decisionCooldown--;
            return false;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return this.bee.getTarget() == null
                && this.wanderTarget != null
                && this.travelTicksLeft > 0
                && this.bee.distanceToSqr(this.wanderTarget) > 2.25;
    }

    @Override
    public void stop() {
        this.wanderTarget = null;
        this.travelTicksLeft = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (this.wanderTarget == null) {
            return;
        }
        this.travelTicksLeft--;
        if (this.bee.horizontalCollision) {
            this.wanderTarget = null;
            this.travelTicksLeft = 0;
            return;
        }
        this.bee.getMoveControl().setWantedPosition(
                this.wanderTarget.x, this.wanderTarget.y, this.wanderTarget.z, this.speedModifier);
    }

    @Override
    public void start() {
        this.decisionCooldown = 25;
        this.wanderTarget = null;
        this.travelTicksLeft = 0;
        if (!(this.bee.level() instanceof ServerLevel level) || !(this.bee instanceof IsDeathMobData data)) {
            return;
        }
        CompoundTag state = data.isdeath$getModuleState();
        BlockPos hivePos = TinySwarmHiveManager.getBoundHivePos(state);

        if (hivePos != null && TinySwarmHiveManager.isIntactHive(level, hivePos)) {
            moveAroundHive(level, hivePos);
            return;
        }

        moveWithHomelessPack(level, state);
    }

    private void moveAroundHive(ServerLevel level, BlockPos hivePos) {
        Vec3 hiveCenter = Vec3.atCenterOf(hivePos);
        int liveCount = TinySwarmHiveManager.getCachedLiveBeeCount(level, hivePos);

        // Return home directly when the swarm has fallen below 25 or the bee drifted outside patrol range
        if (liveCount < TinySwarmHiveManager.MAX_SWARM_SIZE
                || this.bee.distanceToSqr(hiveCenter)
                > TinySwarmHiveManager.HIVE_PATROL_RADIUS * TinySwarmHiveManager.HIVE_PATROL_RADIUS) {
            Vec3 approach = findDryApproachToHive(level, hivePos);
            if (approach != null) {
                navigateOrDirect(approach);
                return;
            }
        }

        Vec3 patrol = findDryPointNear(level, hiveCenter, (int) TinySwarmHiveManager.HIVE_PATROL_RADIUS);
        if (patrol != null) {
            navigateOrDirect(patrol);
        }
    }

    private void moveWithHomelessPack(ServerLevel level, CompoundTag state) {
        UUID swarmId = TinySwarmHiveManager.ensureSwarmId(state, this.bee.getRandom());
        Vec3 packCenter = TinySwarmHiveManager.computeHomelessPackCenter(level, this.bee, state);
        Vec3 drift = TinySwarmHiveManager.computePackDriftDirection(swarmId, level.getGameTime());

        Vec3 anchor;
        if (packCenter != null && this.bee.distanceToSqr(packCenter) > PACK_COHESION_PULL_DIST_SQR) {
            anchor = packCenter.add(drift.scale(3.0));
        } else {
            Vec3 base = packCenter != null ? packCenter : this.bee.position();
            anchor = base.add(drift.scale(7.5));
        }

        Vec3 target = findDryPointNear(level, anchor, 5);
        if (target == null) {
            target = BeeModule.findDryHoverPos(this.bee, 8, 4);
        }
        if (target != null) {
            navigateOrDirect(target);
        }
    }

    @Nullable
    private Vec3 findDryApproachToHive(ServerLevel level, BlockPos hivePos) {
        int[][] offsets = {
                {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}
        };
        for (int[] off : offsets) {
            BlockPos pos = hivePos.offset(off[0], off[1], off[2]);
            if (level.getBlockState(pos).isAir()
                    && !BeeModule.isPositionNearFluid(
                            level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
                return Vec3.atCenterOf(pos);
            }
        }
        return Vec3.atCenterOf(hivePos).add(0.0, 1.0, 0.0);
    }

    @Nullable
    private Vec3 findDryPointNear(ServerLevel level, Vec3 anchor, int horizontalRadius) {
        RandomSource random = this.bee.getRandom();
        for (int attempt = 0; attempt < 8; attempt++) {
            double rx = anchor.x + (random.nextDouble() * 2.0 - 1.0) * horizontalRadius;
            double rz = anchor.z + (random.nextDouble() * 2.0 - 1.0) * horizontalRadius;
            int bx = (int) Math.floor(rx);
            int bz = (int) Math.floor(rz);
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            double ry = Math.max(groundY + 1.5, Math.min(anchor.y + (random.nextDouble() * 4.0 - 2.0), groundY + 6.0));
            BlockPos pos = BlockPos.containing(rx, ry, rz);
            if (level.isLoaded(pos)
                    && level.getBlockState(pos).isAir()
                    && !BeeModule.isPositionNearFluid(level, rx, ry, rz)) {
                return new Vec3(rx, ry, rz);
            }
        }
        return null;
    }

    private void navigateOrDirect(Vec3 target) {
        this.bee.getNavigation().stop();
        this.wanderTarget = target;
        this.travelTicksLeft = 45;
        this.bee.getMoveControl().setWantedPosition(target.x, target.y, target.z, this.speedModifier);
    }
}
