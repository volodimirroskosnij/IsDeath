package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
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
        PufikRuntimeState rt = PufikBeeController.ensureFlockStateLoaded(this.bee, state);
        if (rt.meadowRest && rt.meadowPos != null) {
            tickMeadowRest(level, state, rt);
        } else {
            tickHighAltitudeMigration(level, state, rt);
        }
    }

    private void tickHighAltitudeMigration(ServerLevel level, CompoundTag state, PufikRuntimeState rt) {
        List<Bee> flockMates = findNearbyWildFlock(level, rt);

        // If any flockmate already settled on a flower meadow, descend and join them
        if (rt.meadowCooldownTicks <= 0) {
            for (int i = 0, size = flockMates.size(); i < size; i++) {
                Bee mate = flockMates.get(i);
                if (!mate.isAlive() || !(mate instanceof IsDeathMobData mateData)) {
                    continue;
                }
                PufikRuntimeState mateRt = PufikBeeController.ensureFlockStateLoaded(
                        mate, mateData.isdeath$getModuleState());
                if (mateRt.meadowRest && mateRt.meadowPos != null
                        && !TinySwarmHiveManager.hasTinyBeesNear(level, mateRt.meadowPos, 24.0)) {
                    int remaining = Math.max(
                            PufikBeeController.MIN_MEADOW_REST_TICKS / 2,
                            mateRt.meadowRestTicks
                    );
                    enterMeadowRest(state, rt, mateRt.meadowPos, remaining);
                    return;
                }
            }
        }

        // Periodically scan terrain below for a flower meadow biome or cluster of >= 5 flowers
        if (rt.meadowCooldownTicks <= 0
                && Math.floorMod(this.bee.tickCount + this.bee.getId(), MEADOW_SCAN_INTERVAL_TICKS) == 0) {
            BlockPos meadow = findFlowerMeadowBelow(level, this.bee.getBlockX(), this.bee.getBlockZ());
            if (meadow != null && !TinySwarmHiveManager.hasTinyBeesNear(level, meadow, 24.0)) {
                int restTicks = PufikBeeController.MIN_MEADOW_REST_TICKS
                        + this.bee.getRandom().nextInt(
                                PufikBeeController.MAX_MEADOW_REST_TICKS
                                        - PufikBeeController.MIN_MEADOW_REST_TICKS + 1);
                enterMeadowRest(state, rt, meadow, restTicks);
                return;
            }
        }

        // Align migration heading with flock leader (lowest UUID) so flocks travel together
        double dirX = rt.migrationDirX;
        double dirZ = rt.migrationDirZ;
        if (dirX * dirX + dirZ * dirZ < 0.01) {
            double angle = this.bee.getRandom().nextDouble() * Math.PI * 2.0;
            dirX = Math.cos(angle);
            dirZ = Math.sin(angle);
            rt.migrationDirX = dirX;
            rt.migrationDirZ = dirZ;
        }

        Bee leader = this.bee;
        double sumX = this.bee.getX();
        double sumZ = this.bee.getZ();
        double sepX = 0.0;
        double sepZ = 0.0;
        for (int i = 0, size = flockMates.size(); i < size; i++) {
            Bee mate = flockMates.get(i);
            sumX += mate.getX();
            sumZ += mate.getZ();
            if (mate.getUUID().compareTo(leader.getUUID()) < 0) {
                leader = mate;
            }
            double dx = this.bee.getX() - mate.getX();
            double dz = this.bee.getZ() - mate.getZ();
            double distSqr = dx * dx + dz * dz;
            if (distSqr > 1.0E-4 && distSqr < SEPARATION_DISTANCE * SEPARATION_DISTANCE) {
                double dist = Math.sqrt(distSqr);
                double push = (SEPARATION_DISTANCE - dist) / SEPARATION_DISTANCE;
                sepX += (dx / dist) * push;
                sepZ += (dz / dist) * push;
            }
        }

        if (leader != this.bee && leader instanceof IsDeathMobData leaderData) {
            PufikRuntimeState leaderRt = PufikBeeController.ensureFlockStateLoaded(
                    leader, leaderData.isdeath$getModuleState());
            double ldx = leaderRt.migrationDirX;
            double ldz = leaderRt.migrationDirZ;
            if (ldx * ldx + ldz * ldz > 0.01) {
                dirX = Mth.lerp(0.15, dirX, ldx);
                dirZ = Mth.lerp(0.15, dirZ, ldz);
                double norm = Math.sqrt(dirX * dirX + dirZ * dirZ);
                if (norm > 1e-4) {
                    dirX /= norm;
                    dirZ /= norm;
                }
                rt.migrationDirX = dirX;
                rt.migrationDirZ = dirZ;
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

    private void tickMeadowRest(ServerLevel level, CompoundTag state, PufikRuntimeState rt) {
        rt.meadowRestTicks--;
        boolean infested = rt.meadowPos != null
                && Math.floorMod(this.bee.tickCount + this.bee.getId(), 20) == 0
                && TinySwarmHiveManager.hasTinyBeesNear(level, rt.meadowPos, 20.0);
        if (rt.meadowRestTicks <= 0 || infested) {
            rt.meadowRest = false;
            rt.meadowPos = null;
            rt.meadowRestTicks = 0;
            rt.meadowCooldownTicks = MEADOW_LEAVE_COOLDOWN_TICKS;
            double newAngle = this.bee.getRandom().nextDouble() * Math.PI * 2.0;
            rt.migrationDirX = Math.cos(newAngle);
            rt.migrationDirZ = Math.sin(newAngle);
            PufikBeeController.flushFlockStateToNbt(this.bee, state);
            this.meadowDriftTarget = null;
            return;
        }

        BlockPos meadowPos = rt.meadowPos;
        if (meadowPos == null) {
            return;
        }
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

    private void enterMeadowRest(CompoundTag state, PufikRuntimeState rt, BlockPos meadowPos, int restTicks) {
        rt.meadowRest = true;
        rt.meadowPos = meadowPos.immutable();
        rt.meadowRestTicks = restTicks;
        PufikBeeController.flushFlockStateToNbt(this.bee, state);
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

    private List<Bee> findNearbyWildFlock(ServerLevel level, PufikRuntimeState runtime) {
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

        int minY = Math.max(level.getMinBuildHeight(), surfaceY - 1);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, surfaceY + 1);
        int minCx = SectionPos.blockToSectionCoord(bx - 6);
        int maxCx = SectionPos.blockToSectionCoord(bx + 6);
        int minCz = SectionPos.blockToSectionCoord(bz - 6);
        int maxCz = SectionPos.blockToSectionCoord(bz + 6);
        int minSy = SectionPos.blockToSectionCoord(minY);
        int maxSy = SectionPos.blockToSectionCoord(maxY);

        int flowers = 0;
        for (int cx = minCx; cx <= maxCx; cx++) {
            int xStart = Math.max(bx - 6, SectionPos.sectionToBlockCoord(cx));
            int xEnd = Math.min(bx + 6, SectionPos.sectionToBlockCoord(cx) + 15);
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                int zStart = Math.max(bz - 6, SectionPos.sectionToBlockCoord(cz));
                int zEnd = Math.min(bz + 6, SectionPos.sectionToBlockCoord(cz) + 15);
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = minSy; sy <= maxSy; sy++) {
                    int secIdx = chunk.getSectionIndexFromSectionY(sy);
                    if (secIdx < 0 || secIdx >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[secIdx];
                    if (section == null || section.hasOnlyAir()
                            || !section.maybeHas(s -> s.is(BlockTags.FLOWERS))) {
                        continue;
                    }
                    int yStart = Math.max(minY, SectionPos.sectionToBlockCoord(sy));
                    int yEnd = Math.min(maxY, SectionPos.sectionToBlockCoord(sy) + 15);
                    for (int x = xStart; x <= xEnd; x++) {
                        int lx = x & 15;
                        for (int y = yStart; y <= yEnd; y++) {
                            int ly = y & 15;
                            for (int z = zStart; z <= zEnd; z++) {
                                if (section.getBlockState(lx, ly, z & 15).is(BlockTags.FLOWERS)) {
                                    flowers++;
                                    if (flowers >= PufikBeeController.MEADOW_FLOWER_THRESHOLD) {
                                        return surfacePos;
                                    }
                                }
                            }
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
