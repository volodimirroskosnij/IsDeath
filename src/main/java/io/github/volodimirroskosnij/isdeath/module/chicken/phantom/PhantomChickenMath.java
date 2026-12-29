package io.github.volodimirroskosnij.isdeath.module.chicken.phantom;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Pure constants, eligibility predicates, spatial math, and deterministic owner tie-breaking
 * for the {@code phantom} Chicken module.
 */
public final class PhantomChickenMath {

    public static final double EFFECT_RADIUS = 100.0;
    public static final double EFFECT_RADIUS_SQR = EFFECT_RADIUS * EFFECT_RADIUS;

    public static final double CLUSTER_DEDUP_RADIUS = 24.0;
    public static final double CLUSTER_DEDUP_RADIUS_SQR = CLUSTER_DEDUP_RADIUS * CLUSTER_DEDUP_RADIUS;

    public static final double PLAYER_WAKE_RADIUS = EFFECT_RADIUS + 32.0;
    public static final double PLAYER_WAKE_RADIUS_SQR = PLAYER_WAKE_RADIUS * PLAYER_WAKE_RADIUS;

    public static final double MOVE_RESCAN_THRESHOLD = 16.0;
    public static final double MOVE_RESCAN_THRESHOLD_SQR = MOVE_RESCAN_THRESHOLD * MOVE_RESCAN_THRESHOLD;

    public static final int MOVE_RESCAN_COOLDOWN_TICKS = 20;
    public static final int PERIODIC_SCAN_INTERVAL_TICKS = 100;
    public static final int MAX_MODULAR_REPLACEMENTS_PER_TICK = 4;
    public static final int PHANTOM_CHICKEN_MIN_EGG_TIME = 6000;

    private static final double DIST_TIE_EPSILON = 1.0e-9;

    private PhantomChickenMath() {
    }

    public static boolean isWithinEffectRadiusSqr(double distSqr) {
        return distSqr <= EFFECT_RADIUS_SQR;
    }

    public static boolean isWithinClusterDedupSqr(double distSqr) {
        return distSqr <= CLUSTER_DEDUP_RADIUS_SQR;
    }

    public static boolean isWithinPlayerWakeSqr(double distSqr) {
        return distSqr <= PLAYER_WAKE_RADIUS_SQR;
    }

    public static boolean hasMovedEnoughForRescan(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz >= MOVE_RESCAN_THRESHOLD_SQR;
    }

    public static int computeInitialScanStagger(int entityId) {
        return Math.floorMod(entityId, PERIODIC_SCAN_INTERVAL_TICKS);
    }

    /**
     * Deterministic closest-owner comparator within {@value #EFFECT_RADIUS} blocks,
     * breaking exact distance ties stably by {@link UUID#compareTo(UUID)}.
     */
    public static boolean isBetterOwnerCandidate(
            double candidateDistSqr,
            @Nullable UUID candidateUuid,
            double currentBestDistSqr,
            @Nullable UUID currentBestUuid
    ) {
        if (candidateUuid == null || !isWithinEffectRadiusSqr(candidateDistSqr)) {
            return false;
        }
        if (currentBestUuid == null) {
            return true;
        }
        if (candidateDistSqr < currentBestDistSqr - DIST_TIE_EPSILON) {
            return true;
        }
        if (Math.abs(candidateDistSqr - currentBestDistSqr) <= DIST_TIE_EPSILON) {
            return candidateUuid.compareTo(currentBestUuid) < 0;
        }
        return false;
    }

    /**
     * Returns {@code true} for all land/flying {@link Animal}s (including all animal modules in Is Death),
     * aquatic {@link WaterAnimal}s (squids, dolphins, fish, tadpoles), and {@link AmbientCreature}s (bats).
     */
    public static boolean isEligibleAnimalType(@Nullable Entity entity) {
        return entity instanceof Animal
                || entity instanceof WaterAnimal
                || entity instanceof AmbientCreature;
    }

    /**
     * Returns {@code true} for entities that must never be turned into phantoms:
     * Phantom Chickens themselves, Name-Tagged mobs, player-tamed pets (including tamed Pufik Bees),
     * bucket-released aquarium mobs, leashed mobs, and player-ridden mounts.
     */
    public static boolean isProtectedFromPhantomization(@Nullable Mob mob) {
        if (mob == null || !mob.isAlive() || mob.isRemoved()) {
            return true;
        }
        if (PhantomChickenModule.isPhantomChicken(mob)) {
            return true;
        }
        if (mob.hasCustomName()) {
            return true;
        }
        if (mob instanceof TamableAnimal tamable && tamable.isTame()) {
            return true;
        }
        if (mob instanceof Camel camel) {
            if (camel.isSaddled()) {
                return true;
            }
        } else if (mob instanceof AbstractHorse horse && horse.isTamed()) {
            return true;
        }
        MobModule activeModule = ModuleRegistry.getActiveModule(mob);
        if (activeModule != null && activeModule.isProtectedFromPhantomization(mob)) {
            return true;
        }
        if (mob instanceof Bucketable bucketable && bucketable.fromBucket()) {
            return true;
        }
        if (mob.isLeashed()) {
            return true;
        }
        if (mob.isVehicle()) {
            for (Entity passenger : mob.getPassengers()) {
                if (passenger instanceof Player) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isEligibleForPhantomization(@Nullable Mob mob) {
        return isEligibleAnimalType(mob) && !isProtectedFromPhantomization(mob);
    }
}
