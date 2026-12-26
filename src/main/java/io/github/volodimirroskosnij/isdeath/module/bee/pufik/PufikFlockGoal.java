package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Wild sky-flock migration and flower-meadow resting/grazing AI for {@link PufikBeeModule}.
 * Wild Pufiks band into cohesive flocks cruising at high altitude below sky limit, descend onto
 * flower meadows to rest &amp; graze for 2-4 minutes, then ascend to migrate across the world again.
 */
public final class PufikFlockGoal extends Goal {

    private static final double FLOCK_SCAN_RADIUS = 36.0;
    private static final double COHESION_THRESHOLD = 10.0;
    private static final double SEPARATION_DISTANCE = 5.5;
    private static final double MIGRATION_HORIZONTAL_SPEED = 0.24;
    private static final double MIGRATION_VERTICAL_SPEED = 0.20;
    private static final double MEADOW_DRIFT_SPEED = 0.14;
    private static final double MEADOW_ROAM_RADIUS = 9.0;
    private static final int FLOCK_SCAN_INTERVAL_TICKS = 15;
    private static final int MEADOW_SCAN_INTERVAL_TICKS = 100;
    private static final int MEADOW_LEAVE_COOLDOWN_TICKS = 600;

    private final Bee bee;
    @Nullable
    private Vec3 meadowDriftTarget;
    private int meadowDriftTimer;

    public PufikFlockGoal(Bee bee) {
        this.bee = bee;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return !PufikBeeModule.isTamed(this.bee) && !this.bee.isVehicle();
    }

    @Override
    public boolean canContinueToUse() {
        return !PufikBeeModule.isTamed(this.bee) && !this.bee.isVehicle();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (PufikBeeModule.isTamed(this.bee) || this.bee.isVehicle()) {
            return;
        }
        if (!(this.bee.level() instanceof ServerLevel level) || !(this.bee instanceof IsDeathMobData data)) {
            return;
        }
        CompoundTag state = data.isdeath$getModuleState();
        String mode = state.getString(PufikBeeController.TAG_FLOCK_MODE);
        if (PufikBeeController.MODE_MEADOW_REST.equals(mode)
                && state.getBoolean(PufikBeeController.TAG_HAS_MEADOW)) {
            tickMeadowRest(level, state);
        } else {
            tickHighAltitudeMigration(level, state);
        }
    }

    private void tickHighAltitudeMigration(ServerLevel level, CompoundTag state) {
        List<Bee> flockMates = findNearbyWildFlock(level);

        // If any flockmate already settled on a flower meadow, descend and join them
        for (Bee mate : flockMates) {
            CompoundTag mateState = ((IsDeathMobData) mate).isdeath$getModuleState();
            if (PufikBeeController.MODE_MEADOW_REST.equals(mateState.getString(PufikBeeController.TAG_FLOCK_MODE))
                    && mateState.getBoolean(PufikBeeController.TAG_HAS_MEADOW)
                    && state.getInt(PufikBeeController.TAG_MEADOW_COOLDOWN_TICKS) <= 0) {
                BlockPos mateMeadow = new BlockPos(
                        mateState.getInt(PufikBeeController.TAG_MEADOW_X),
                        mateState.getInt(PufikBeeController.TAG_MEADOW_Y),
                        mateState.getInt(PufikBeeController.TAG_MEADOW_Z)
                );
                int remaining = Math.max(
                        PufikBeeController.MIN_MEADOW_REST_TICKS / 2,
                        mateState.getInt(PufikBeeController.TAG_MEADOW_REST_TICKS)
                );
                enterMeadowRest(state, mateMeadow, remaining);
                return;
            }
        }

        // Periodically scan terrain below for a flower meadow biome or cluster of >= 5 flowers
        if (state.getInt(PufikBeeController.TAG_MEADOW_COOLDOWN_TICKS) <= 0
                && Math.floorMod(this.bee.tickCount + this.bee.getId(), MEADOW_SCAN_INTERVAL_TICKS) == 0) {
            BlockPos meadow = findFlowerMeadowBelow(level, this.bee.getBlockX(), this.bee.getBlockZ());
            if (meadow != null) {
                int restTicks = PufikBeeController.MIN_MEADOW_REST_TICKS
                        + this.bee.getRandom().nextInt(
                                PufikBeeController.MAX_MEADOW_REST_TICKS
                                        - PufikBeeController.MIN_MEADOW_REST_TICKS + 1);
                enterMeadowRest(state, meadow, restTicks);
                return;
            }
        }

        // Align migration heading with flock leader (lowest UUID) so flocks travel together
        double dirX = state.getDouble(PufikBeeController.TAG_MIGRATION_DIR_X);
        double dirZ = state.getDouble(PufikBeeController.TAG_MIGRATION_DIR_Z);
        if (dirX * dirX + dirZ * dirZ < 0.01) {
            double angle = this.bee.getRandom().nextDouble() * Math.PI * 2.0;
            dirX = Math.cos(angle);
            dirZ = Math.sin(angle);
            state.putDouble(PufikBeeController.TAG_MIGRATION_DIR_X, dirX);
            state.putDouble(PufikBeeController.TAG_MIGRATION_DIR_Z, dirZ);
        }

        Bee leader = this.bee;
        double sumX = this.bee.getX();
        double sumZ = this.bee.getZ();
        double sepX = 0.0;
        double sepZ = 0.0;
        for (Bee mate : flockMates) {
            sumX += mate.getX();
            sumZ += mate.getZ();
            if (mate.getUUID().compareTo(leader.getUUID()) < 0) {
                leader = mate;
            }
            double dx = this.bee.getX() - mate.getX();
            double dz = this.bee.getZ() - mate.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 0.01 && dist < SEPARATION_DISTANCE) {
                double push = (SEPARATION_DISTANCE - dist) / SEPARATION_DISTANCE;
                sepX += (dx / dist) * push;
                sepZ += (dz / dist) * push;
            }
        }

        if (leader != this.bee) {
            CompoundTag leaderState = ((IsDeathMobData) leader).isdeath$getModuleState();
            double ldx = leaderState.getDouble(PufikBeeController.TAG_MIGRATION_DIR_X);
            double ldz = leaderState.getDouble(PufikBeeController.TAG_MIGRATION_DIR_Z);
            if (ldx * ldx + ldz * ldz > 0.01) {
                dirX = Mth.lerp(0.15, dirX, ldx);
                dirZ = Mth.lerp(0.15, dirZ, ldz);
                double norm = Math.sqrt(dirX * dirX + dirZ * dirZ);
                if (norm > 1e-4) {
                    dirX /= norm;
                    dirZ /= norm;
                }
                state.putDouble(PufikBeeController.TAG_MIGRATION_DIR_X, dirX);
                state.putDouble(PufikBeeController.TAG_MIGRATION_DIR_Z, dirZ);
            }
        }

        // Compute flock cohesion pull
        double cohX = 0.0;
        double cohZ = 0.0;
        if (!flockMates.isEmpty()) {
            int count = flockMates.size() + 1;
            double cx = sumX / count - this.bee.getX();
            double cz = sumZ / count - this.bee.getZ();
            double dist = Math.sqrt(cx * cx + cz * cz);
            if (dist > COHESION_THRESHOLD) {
                cohX = (cx / dist) * 0.45;
                cohZ = (cz / dist) * 0.45;
            }
        }

        double steerX = dirX + cohX + sepX * 0.6;
        double steerZ = dirZ + cohZ + sepZ * 0.6;
        double hLen = Math.sqrt(steerX * steerX + steerZ * steerZ);
        if (hLen > 1e-4) {
            steerX = (steerX / hLen) * MIGRATION_HORIZONTAL_SPEED;
            steerZ = (steerZ / hLen) * MIGRATION_HORIZONTAL_SPEED;
        }

        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                this.bee.getBlockX(), this.bee.getBlockZ());
        double targetY = PufikBeeController.computeMigrationAltitude(surfaceY);
        double dy = targetY - this.bee.getY();
        double steerY = Mth.clamp(dy * 0.06, -MIGRATION_VERTICAL_SPEED, MIGRATION_VERTICAL_SPEED);
        if (this.bee.horizontalCollision) {
            steerY = Math.max(steerY, MIGRATION_VERTICAL_SPEED);
        }

        applySmoothFlight(new Vec3(steerX, steerY, steerZ));
    }

    private void tickMeadowRest(ServerLevel level, CompoundTag state) {
        int restTicks = state.getInt(PufikBeeController.TAG_MEADOW_REST_TICKS) - 1;
        state.putInt(PufikBeeController.TAG_MEADOW_REST_TICKS, restTicks);
        if (restTicks <= 0) {
            state.putString(PufikBeeController.TAG_FLOCK_MODE, PufikBeeController.MODE_MIGRATING);
            state.putBoolean(PufikBeeController.TAG_HAS_MEADOW, false);
            state.putInt(PufikBeeController.TAG_MEADOW_COOLDOWN_TICKS, MEADOW_LEAVE_COOLDOWN_TICKS);
            double newAngle = this.bee.getRandom().nextDouble() * Math.PI * 2.0;
            state.putDouble(PufikBeeController.TAG_MIGRATION_DIR_X, Math.cos(newAngle));
            state.putDouble(PufikBeeController.TAG_MIGRATION_DIR_Z, Math.sin(newAngle));
            this.meadowDriftTarget = null;
            return;
        }

        BlockPos meadowPos = new BlockPos(
                state.getInt(PufikBeeController.TAG_MEADOW_X),
                state.getInt(PufikBeeController.TAG_MEADOW_Y),
                state.getInt(PufikBeeController.TAG_MEADOW_Z)
        );
        if (--this.meadowDriftTimer <= 0 || this.meadowDriftTarget == null
                || this.bee.distanceToSqr(this.meadowDriftTarget) < 4.0) {
            this.meadowDriftTimer = 60 + this.bee.getRandom().nextInt(60);
            this.meadowDriftTarget = pickMeadowHoverPoint(level, meadowPos);
        }

        Vec3 delta = this.meadowDriftTarget.subtract(this.bee.position());
        double dist = delta.length();
        Vec3 targetVel = dist > 0.5
                ? delta.scale(Math.min(MEADOW_DRIFT_SPEED, dist * 0.12) / dist)
                : Vec3.ZERO;
        if (BeeModule.isPositionNearFluid(
                level,
                this.bee.getX() + targetVel.x,
                this.bee.getY() + targetVel.y,
                this.bee.getZ() + targetVel.z
        )) {
            targetVel = new Vec3(targetVel.x, Math.max(0.08, targetVel.y), targetVel.z);
        }
        applySmoothFlight(targetVel);
    }

    private void enterMeadowRest(CompoundTag state, BlockPos meadowPos, int restTicks) {
        state.putString(PufikBeeController.TAG_FLOCK_MODE, PufikBeeController.MODE_MEADOW_REST);
        state.putBoolean(PufikBeeController.TAG_HAS_MEADOW, true);
        state.putInt(PufikBeeController.TAG_MEADOW_X, meadowPos.getX());
        state.putInt(PufikBeeController.TAG_MEADOW_Y, meadowPos.getY());
        state.putInt(PufikBeeController.TAG_MEADOW_Z, meadowPos.getZ());
        state.putInt(PufikBeeController.TAG_MEADOW_REST_TICKS, restTicks);
        this.meadowDriftTarget = null;
        this.meadowDriftTimer = 0;
    }

    private Vec3 pickMeadowHoverPoint(ServerLevel level, BlockPos meadowPos) {
        for (int attempt = 0; attempt < 6; attempt++) {
            double rx = meadowPos.getX() + 0.5 + (this.bee.getRandom().nextDouble() * 2.0 - 1.0) * MEADOW_ROAM_RADIUS;
            double rz = meadowPos.getZ() + 0.5 + (this.bee.getRandom().nextDouble() * 2.0 - 1.0) * MEADOW_ROAM_RADIUS;
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(rx), (int) Math.floor(rz));
            double ry = Math.max(meadowPos.getY() + 1.6, groundY + 1.8) + this.bee.getRandom().nextDouble() * 1.8;
            if (!BeeModule.isPositionNearFluid(level, rx, ry, rz)) {
                return new Vec3(rx, ry, rz);
            }
        }
        return new Vec3(meadowPos.getX() + 0.5, meadowPos.getY() + 2.5, meadowPos.getZ() + 0.5);
    }

    private List<Bee> findNearbyWildFlock(ServerLevel level) {
        PufikRuntimeState runtime = PufikBeeController.getOrCreateRuntimeState(this.bee);
        long now = level.getGameTime();
        if (runtime.nextFlockScanTick < 0L || now >= runtime.nextFlockScanTick) {
            runtime.nextFlockScanTick = now + FLOCK_SCAN_INTERVAL_TICKS;
            runtime.cachedFlockMates = level.getEntitiesOfClass(
                    Bee.class,
                    this.bee.getBoundingBox().inflate(FLOCK_SCAN_RADIUS),
                    other -> other != this.bee
                            && other.isAlive()
                            && PufikBeeModule.isPufikBee(other)
                            && !PufikBeeModule.isTamed(other)
                            && !other.isVehicle()
            );
        }
        return runtime.cachedFlockMates;
    }

    @Nullable
    public static BlockPos findFlowerMeadowBelow(ServerLevel level, int bx, int bz) {
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        BlockPos surfacePos = new BlockPos(bx, surfaceY, bz);
        if (!level.isLoaded(surfacePos)) {
            return null;
        }
        if (BeeModule.isFluidHazardAt(level, surfacePos) || BeeModule.isFluidHazardAt(level, surfacePos.below())) {
            return null;
        }

        Holder<Biome> biome = level.getBiome(surfacePos);
        if (biome.is(Biomes.FLOWER_FOREST)
                || biome.is(Biomes.MEADOW)
                || biome.is(Biomes.SUNFLOWER_PLAINS)
                || biome.is(Biomes.CHERRY_GROVE)) {
            return surfacePos;
        }

        int flowers = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    cursor.set(bx + dx, surfaceY + dy, bz + dz);
                    if (level.getBlockState(cursor).is(BlockTags.FLOWERS)) {
                        flowers++;
                        if (flowers >= PufikBeeController.MEADOW_FLOWER_THRESHOLD) {
                            return surfacePos;
                        }
                    }
                }
            }
        }
        return null;
    }

    private void applySmoothFlight(Vec3 targetVel) {
        Vec3 current = this.bee.getDeltaMovement();
        Vec3 next = new Vec3(
                Mth.lerp(0.18, current.x, targetVel.x),
                Mth.lerp(0.18, current.y, targetVel.y),
                Mth.lerp(0.18, current.z, targetVel.z)
        );
        this.bee.setDeltaMovement(next);
        if (next.horizontalDistanceSqr() > 1e-4) {
            float targetYaw = (float) (Mth.atan2(next.z, next.x) * (180.0 / Math.PI)) - 90.0f;
            float smoothYaw = Mth.rotLerp(0.15f, this.bee.getYRot(), targetYaw);
            this.bee.setYRot(smoothYaw);
            this.bee.setYBodyRot(smoothYaw);
            this.bee.setYHeadRot(smoothYaw);
        }
    }
}
