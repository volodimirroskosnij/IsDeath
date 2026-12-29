package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.phys.Vec3;

/**
 * Panic-flight AI for unmounted {@link PufikBeeModule}: whenever any Tiny Bee ({@link TinyBeeModule})
 * comes within {@link #FLEE_DETECT_RADIUS} blocks, Pufik swiftly flees away and upward until all
 * Tiny Bees are beyond {@link #FLEE_SAFE_DISTANCE} blocks, while strictly avoiding fluids.
 * Uses a shared per-entity scan cache ({@link #THREAT_SCAN_INTERVAL_TICKS}) to stay O(1) on non-scan ticks.
 * Never overrides a mounted player's control.
 */
public final class PufikFleeTinyBeesGoal extends Goal {

    public static final double FLEE_DETECT_RADIUS = 14.0;
    public static final double FLEE_SAFE_DISTANCE = 20.0;
    public static final double FLEE_SPEED = 0.48;
    public static final double FLEE_UPWARD_BIAS = 0.35;
    public static final int THREAT_SCAN_INTERVAL_TICKS = 10;

    private final Bee bee;
    private int effectCooldown;

    public PufikFleeTinyBeesGoal(Bee bee) {
        this.bee = bee;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /**
     * Pure deterministic inverse-distance weighted flee vector away from nearby Tiny Bee threats,
     * with gentle upward lift so Pufik rises above swarms and canopies.
     */
    public static Vec3 computeFleeDirection(Vec3 pufikPos, List<Vec3> threatPositions, double currentY) {
        if (threatPositions.isEmpty()) {
            return Vec3.ZERO;
        }
        double sumX = 0.0;
        double sumY = 0.0;
        double sumZ = 0.0;
        for (Vec3 threat : threatPositions) {
            Vec3 away = pufikPos.subtract(threat);
            double dist = away.length();
            if (dist < 1e-4) {
                sumX += 1.0;
                continue;
            }
            double weight = 1.0 / Math.max(dist, 0.5);
            sumX += (away.x / dist) * weight;
            sumY += (away.y / dist) * weight;
            sumZ += (away.z / dist) * weight;
        }

        double horizLen = Math.sqrt(sumX * sumX + sumZ * sumZ);
        if (horizLen < 1e-4) {
            sumX = 1.0;
            sumZ = 0.0;
        } else {
            sumX /= horizLen;
            sumZ /= horizLen;
        }

        double desiredY = currentY < PufikBeeController.MIGRATION_MAX_ALTITUDE
                ? Mth.clamp(sumY * 0.35 + FLEE_UPWARD_BIAS, 0.12, 0.55)
                : Math.min(0.0, sumY * 0.25);

        Vec3 dir = new Vec3(sumX, desiredY, sumZ);
        double len = dir.length();
        return len > 1e-4 ? dir.scale(1.0 / len) : Vec3.ZERO;
    }

    static boolean hasCachedThreat(ServerLevel level, Bee bee, boolean requireDetectRadius) {
        PufikRuntimeState runtime = refreshThreatCacheIfDue(level, bee);
        return requireDetectRadius ? runtime.hasTinyThreatInDetectRadius : runtime.hasTinyThreatInSafeRadius;
    }

    private static PufikRuntimeState refreshThreatCacheIfDue(ServerLevel level, Bee bee) {
        PufikRuntimeState runtime = PufikBeeController.getOrCreateRuntimeState(bee);
        long now = level.getGameTime();
        if (runtime.nextTinyThreatScanTick >= 0L && now < runtime.nextTinyThreatScanTick) {
            return runtime;
        }
        runtime.nextTinyThreatScanTick = now + THREAT_SCAN_INTERVAL_TICKS;

        double detectSqr = FLEE_DETECT_RADIUS * FLEE_DETECT_RADIUS;
        List<Bee> threats = TinySwarmHiveManager.findTinyBeesWithin(level, bee, FLEE_SAFE_DISTANCE);

        if (threats.isEmpty()) {
            runtime.hasTinyThreatInDetectRadius = false;
            runtime.hasTinyThreatInSafeRadius = false;
            runtime.cachedFleeDirection = Vec3.ZERO;
            return runtime;
        }

        boolean inDetect = false;
        List<Vec3> positions = new ArrayList<>(threats.size());
        for (Bee tiny : threats) {
            positions.add(tiny.position());
            if (!inDetect && tiny.distanceToSqr(bee) <= detectSqr) {
                inDetect = true;
            }
        }
        runtime.hasTinyThreatInDetectRadius = inDetect;
        runtime.hasTinyThreatInSafeRadius = true;
        runtime.cachedFleeDirection = computeFleeDirection(bee.position(), positions, bee.getY());
        return runtime;
    }

    @Override
    public boolean canUse() {
        if (this.bee.isVehicle() || !(this.bee.level() instanceof ServerLevel level)) {
            return false;
        }
        return hasCachedThreat(level, this.bee, true);
    }

    @Override
    public boolean canContinueToUse() {
        if (this.bee.isVehicle() || !(this.bee.level() instanceof ServerLevel level)) {
            return false;
        }
        return hasCachedThreat(level, this.bee, false);
    }

    @Override
    public void start() {
        this.effectCooldown = 0;
        this.bee.getNavigation().stop();
        abandonUnsafeMeadowAndSteerAway();
    }

    private void abandonUnsafeMeadowAndSteerAway() {
        if (PufikBeeModule.isTamed(this.bee) || !(this.bee instanceof IsDeathMobData data)) {
            return;
        }
        CompoundTag state = data.isdeath$getModuleState();
        PufikRuntimeState rt = PufikBeeController.ensureFlockStateLoaded(this.bee, state);
        boolean changed = false;
        if (rt.meadowRest || rt.meadowPos != null) {
            rt.meadowRest = false;
            rt.meadowPos = null;
            rt.meadowRestTicks = 0;
            changed = true;
        }
        if (rt.meadowCooldownTicks < 600) {
            rt.meadowCooldownTicks = 600;
            changed = true;
        }
        Vec3 fleeDir = rt.cachedFleeDirection;
        double hLen = Math.hypot(fleeDir.x, fleeDir.z);
        if (hLen > 1.0e-4) {
            rt.migrationDirX = fleeDir.x / hLen;
            rt.migrationDirZ = fleeDir.z / hLen;
            changed = true;
        }
        if (changed) {
            PufikBeeController.flushFlockStateToNbt(this.bee, state);
        }
    }

    @Override
    public void stop() {
        this.bee.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (this.bee.isVehicle() || !(this.bee.level() instanceof ServerLevel level)) {
            stop();
            return;
        }
        PufikRuntimeState runtime = refreshThreatCacheIfDue(level, this.bee);
        if (!runtime.hasTinyThreatInSafeRadius || runtime.cachedFleeDirection.lengthSqr() < 1e-4) {
            stop();
            return;
        }

        double effectiveFleeSpeed = FLEE_SPEED * PufikBeeModule.getChestSpeedMultiplier(this.bee);
        Vec3 desiredVel = runtime.cachedFleeDirection.scale(effectiveFleeSpeed);
        if (this.bee.horizontalCollision) {
            desiredVel = new Vec3(desiredVel.x, Math.max(desiredVel.y, 0.32), desiredVel.z);
        }
        desiredVel = PufikBeeController.clampVelocityAboveFluid(level, this.bee.position(), desiredVel);
        if (BeeModule.isPositionNearFluid(
                level,
                this.bee.getX() + desiredVel.x,
                this.bee.getY() + desiredVel.y,
                this.bee.getZ() + desiredVel.z
        )) {
            desiredVel = new Vec3(desiredVel.x, Math.max(0.22, desiredVel.y), desiredVel.z);
        }

        Vec3 current = this.bee.getDeltaMovement();
        Vec3 next = new Vec3(
                Mth.lerp(0.32, current.x, desiredVel.x),
                Mth.lerp(0.32, current.y, desiredVel.y),
                Mth.lerp(0.32, current.z, desiredVel.z)
        );
        this.bee.setDeltaMovement(next);

        if (next.horizontalDistanceSqr() > 1e-4) {
            float targetYaw = (float) (Mth.atan2(next.z, next.x) * (180.0 / Math.PI)) - 90.0f;
            float smoothYaw = Mth.rotLerp(0.28f, this.bee.getYRot(), targetYaw);
            this.bee.setYRot(smoothYaw);
            this.bee.setYBodyRot(smoothYaw);
            this.bee.setYHeadRot(smoothYaw);
        }

        if (--this.effectCooldown <= 0) {
            this.effectCooldown = 20;
            level.playSound(null, this.bee.blockPosition(), SoundEvents.BEE_LOOP,
                    SoundSource.NEUTRAL, 0.65f, 1.2f);
            level.sendParticles(
                    ParticleTypes.CLOUD,
                    this.bee.getX(), this.bee.getY() + this.bee.getBbHeight() * 0.45, this.bee.getZ(),
                    3, 0.6, 0.3, 0.6, 0.02
            );
        }
    }
}
