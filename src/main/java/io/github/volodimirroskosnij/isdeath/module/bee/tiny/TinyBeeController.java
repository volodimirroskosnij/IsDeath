package io.github.volodimirroskosnij.isdeath.module.bee.tiny;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.BeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Swarm contagion, hive leash & replenishment, fluid avoidance, target filtering,
 * and endless undead-capable poisonous sting logic for {@link TinyBeeModule}.
 */
public final class TinyBeeController {

    public static final double CONTAGION_RADIUS = 8.0;
    public static final int CONTAGION_SCAN_INTERVAL_TICKS = 20;
    public static final int HIVE_SETTLE_SCAN_INTERVAL_TICKS = 100;
    public static final double REPLENISH_PLAYER_PROXIMITY_RADIUS = 64.0;
    public static final int PERMANENT_ANGER_REFRESH_TICKS = 200;
    public static final int POISON_DURATION_TICKS_DEFAULT = 100;
    public static final int POISON_DURATION_TICKS_HARD = 160;
    public static final int POISON_AMPLIFIER = 0;

    private static final ThreadLocal<Boolean> BYPASS_UNDEAD_POISON = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private TinyBeeController() {
    }

    public static boolean isBypassingUndeadPoisonImmunity() {
        return Boolean.TRUE.equals(BYPASS_UNDEAD_POISON.get());
    }

    public static int computePoisonDurationTicks(Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL -> 0;
            case HARD -> POISON_DURATION_TICKS_HARD;
            case EASY, NORMAL -> POISON_DURATION_TICKS_DEFAULT;
        };
    }

    public static void onAttach(Bee bee, CompoundTag state, boolean initialSpawn) {
        TinySwarmHiveManager.ensureSwarmId(bee, state);

        // Ensure converted/replenished tiny bees never drift back into baby/full-size state
        if (bee.isBaby()) {
            bee.setAge(0);
            bee.setBaby(false);
            bee.refreshDimensions();
        }
        if (bee.level() instanceof ServerLevel serverLevel) {
            TinySwarmHiveManager.ensureActiveRegistered(serverLevel, bee);
            if (initialSpawn || TinySwarmHiveManager.getBoundHivePos(bee, state) != null) {
                TinySwarmHiveManager.tryBindInitialHive(serverLevel, bee, state);
            }
        }
    }

    public static boolean isValidAttackTarget(Bee attacker, LivingEntity candidate) {
        if (candidate == null || candidate == attacker || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate instanceof ArmorStand
                || candidate.isInvulnerable()
                || SilenceCreeperModule.isSilenceCreeper(candidate)
                || FreakCatModule.isInCutscene(candidate)
                || FreakCatVictimTracker.isVictimProtectedInCutscene(candidate)) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (candidate instanceof Bee) {
            return false;
        }
        // Bound bees cannot pursue targets outside their hive leash radius (cheap math before block/fluid check!)
        if (attacker instanceof IsDeathMobData data) {
            BlockPos hivePos = TinySwarmHiveManager.getBoundHivePos(attacker, data.isdeath$getModuleState());
            if (hivePos != null && TinySwarmHiveManager.isHiveIntactCached(attacker.level(), attacker, hivePos)) {
                double dx = candidate.getX() - (hivePos.getX() + 0.5);
                double dy = candidate.getY() - (hivePos.getY() + 0.5);
                double dz = candidate.getZ() - (hivePos.getZ() + 0.5);
                double maxLeashSqr = TinySwarmHiveManager.HIVE_LEASH_RADIUS * TinySwarmHiveManager.HIVE_LEASH_RADIUS;
                if (dx * dx + dy * dy + dz * dz > maxLeashSqr) {
                    return false;
                }
            }
        }
        // Never chase or attack targets inside water, lava, or powder snow
        if (BeeModule.isEntityInFluidHazard(candidate)) {
            return false;
        }
        return true;
    }

    public static boolean canConvertBee(Bee source, Bee candidate) {
        if (candidate == null || candidate == source || !candidate.isAlive()) {
            return false;
        }
        if (candidate.getType() != EntityType.BEE) {
            return false;
        }
        if (TinyBeeModule.isTinyBee(candidate)
                || PufikBeeModule.isPufikBee(candidate)
                || PhantomChickenManager.isPhantom(candidate)) {
            return false;
        }
        MobModule active = ModuleRegistry.getActiveModule(candidate);
        return active == null || !active.isImmuneToTinyBeeConversion(candidate);
    }

    public static void tick(Bee bee, CompoundTag state) {
        if (!(bee.level() instanceof ServerLevel level) || !bee.isAlive()) {
            return;
        }

        TinySwarmHiveManager.ensureSwarmId(bee, state);
        TinySwarmHiveManager.ensureActiveRegistered(level, bee);

        // Ensure converted/replenished tiny bees never drift back into baby/full-size state
        if (bee.isBaby()) {
            bee.setAge(0);
            bee.setBaby(false);
            bee.refreshDimensions();
        }

        // Maintain angry red eyes and clamp HP to tiny max health
        if (bee.getRemainingPersistentAngerTime() < 40) {
            bee.setRemainingPersistentAngerTime(PERMANENT_ANGER_REFRESH_TICKS);
        }
        if (bee.getHealth() > (float) TinyBeeModule.MAX_HEALTH) {
            bee.setHealth((float) TinyBeeModule.MAX_HEALTH);
        }

        // Escape immediately if pushed or knocked into water, lava, or powder snow
        BeeModule.escapeFluidHazardIfSubmerged(bee);

        // Hive integrity, leash enforcement, replenishment, and homeless re-settling
        tickHiveEcology(level, bee, state);

        // Drop invalid targets (converted allies, targets that jumped into water, or out-of-leash targets)
        LivingEntity currentTarget = bee.getTarget();
        if (currentTarget != null && !isValidAttackTarget(bee, currentTarget)) {
            bee.setTarget(null);
        }

        if (Math.floorMod(bee.tickCount + bee.getId(), CONTAGION_SCAN_INTERVAL_TICKS) == 0) {
            spreadContagion(level, bee, state);
        }
    }

    private static void tickHiveEcology(ServerLevel level, Bee bee, CompoundTag state) {
        BlockPos hivePos = TinySwarmHiveManager.getBoundHivePos(bee, state);
        if (hivePos != null) {
            if (!TinySwarmHiveManager.refreshAndCheckHiveIntact(level, bee, hivePos)) {
                TinySwarmHiveManager.clearBoundHive(bee, state, level.getGameTime());
                level.playSound(null, bee.blockPosition(), SoundEvents.BEE_LOOP_AGGRESSIVE,
                        SoundSource.HOSTILE, 0.7f, 1.8f);
                level.sendParticles(
                        ParticleTypes.ANGRY_VILLAGER,
                        bee.getX(), bee.getY() + 0.2, bee.getZ(),
                        3, 0.2, 0.2, 0.2, 0.02
                );
                return;
            }

            Vec3 hiveCenter = Vec3.atCenterOf(hivePos);
            double distSqr = bee.distanceToSqr(hiveCenter);
            double maxLeashSqr = TinySwarmHiveManager.HIVE_LEASH_RADIUS * TinySwarmHiveManager.HIVE_LEASH_RADIUS;
            if (distSqr > maxLeashSqr) {
                bee.setTarget(null);
                Vec3 backDir = hiveCenter.subtract(bee.position()).normalize();
                double targetY = Math.max(hiveCenter.y + 0.5, bee.getY());
                if (!BeeModule.isPositionNearFluid(level, hiveCenter.x, targetY, hiveCenter.z)) {
                    bee.getMoveControl().setWantedPosition(
                            bee.getX() + backDir.x * 4.0,
                            targetY,
                            bee.getZ() + backDir.z * 4.0,
                            1.25
                    );
                }
            } else if (bee.getTarget() == null
                    && distSqr <= TinySwarmHiveManager.HIVE_INTERACT_DISTANCE
                    * TinySwarmHiveManager.HIVE_INTERACT_DISTANCE
                    && (level.players().isEmpty()
                            || level.hasNearbyAlivePlayer(
                                    hiveCenter.x, hiveCenter.y, hiveCenter.z,
                                    REPLENISH_PLAYER_PROXIMITY_RADIUS))) {
                TinySwarmHiveManager.tryReplenishAtHive(level, bee, hivePos, state);
            }
            return;
        }

        // Homeless pack: opportunistically settle into a new intact hive that has room (< 25)
        if (Math.floorMod(bee.tickCount + bee.getId(), HIVE_SETTLE_SCAN_INTERVAL_TICKS) == 0
                && TinySwarmHiveManager.canSettleAfterHiveLoss(state, level.getGameTime())) {
            BlockPos newHive = TinySwarmHiveManager.findNearestAvailableHive(
                    level,
                    bee.blockPosition(),
                    TinySwarmHiveManager.HOMELESS_SETTLE_SEARCH_RADIUS
            );
            if (newHive != null) {
                UUID existingSwarm = TinySwarmHiveManager.findSwarmIdForHive(level, newHive);
                UUID swarmToUse = existingSwarm != null
                        ? existingSwarm
                        : TinySwarmHiveManager.ensureSwarmId(bee, state);
                TinySwarmHiveManager.bindToHive(bee, state, newHive, swarmToUse);
            }
        }
    }

    public static int spreadContagion(ServerLevel level, Bee source, CompoundTag sourceState) {
        AABB searchBox = source.getBoundingBox().inflate(CONTAGION_RADIUS);
        List<Bee> nearbyBees = level.getEntitiesOfClass(Bee.class, searchBox,
                other -> canConvertBee(source, other)
                        && other.distanceToSqr(source) <= CONTAGION_RADIUS * CONTAGION_RADIUS);
        if (nearbyBees.isEmpty()) {
            return 0;
        }

        MobModule registered = ModuleRegistry.get(TinyBeeModule.ID);
        MobModule tinyModule = registered != null ? registered : new TinyBeeModule();
        BlockPos sourceHive = TinySwarmHiveManager.getBoundHivePos(source, sourceState);
        boolean sourceHiveIntact = sourceHive != null && TinySwarmHiveManager.isIntactHive(level, sourceHive);
        UUID sourceSwarm = TinySwarmHiveManager.ensureSwarmId(source, sourceState);
        int converted = 0;

        for (Bee other : nearbyBees) {
            if (convertBeeToTiny(level, other, tinyModule, sourceHiveIntact ? sourceHive : null, sourceSwarm)) {
                converted++;
                if (source.getTarget() == other) {
                    source.setTarget(null);
                }
            }
        }
        return converted;
    }

    public static boolean convertBeeToTiny(ServerLevel level, Bee target, MobModule tinyModule) {
        return convertBeeToTiny(level, target, tinyModule, null, null);
    }

    public static boolean convertBeeToTiny(
            ServerLevel level,
            Bee target,
            MobModule tinyModule,
            @Nullable BlockPos inheritedHive,
            @Nullable UUID inheritedSwarm
    ) {
        if (!(target instanceof IsDeathMobData data)) {
            return false;
        }
        MobModule previous = ModuleRegistry.getActiveModule(target);
        if (previous != null && previous.isImmuneToTinyBeeConversion(target)) {
            return false;
        }
        if (TinyBeeModule.ID.equals(data.isdeath$getModuleId())) {
            return false;
        }
        if (previous != null) {
            previous.onCleanup(target, data.isdeath$getModuleState());
        }
        if (target.isBaby()) {
            target.setAge(0);
            target.setBaby(false);
        }

        data.isdeath$setRolled(true);
        data.isdeath$setModuleId(TinyBeeModule.ID);
        CompoundTag targetState = data.isdeath$getModuleState();
        if (inheritedHive != null
                && TinySwarmHiveManager.getCachedLiveBeeCount(level, inheritedHive)
                < TinySwarmHiveManager.MAX_SWARM_SIZE) {
            TinySwarmHiveManager.bindToHive(target, targetState, inheritedHive, inheritedSwarm);
        } else if (inheritedSwarm != null) {
            targetState.putUUID(TinySwarmHiveManager.TAG_SWARM_ID, inheritedSwarm);
            TinySwarmHiveManager.updateCachedSwarmId(target, inheritedSwarm);
        }
        tinyModule.onAttach(target, targetState, true);
        data.isdeath$setAiApplied(true);
        target.refreshDimensions();

        level.playSound(null, target.blockPosition(), SoundEvents.BEE_LOOP_AGGRESSIVE,
                SoundSource.HOSTILE, 0.7f, 1.85f);
        level.sendParticles(
                ParticleTypes.ANGRY_VILLAGER,
                target.getX(), target.getY() + 0.2, target.getZ(),
                4, 0.15, 0.15, 0.15, 0.02
        );
        return true;
    }

    public static boolean performEndlessPoisonSting(Bee bee, Entity target) {
        float damage = (float) bee.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (damage <= 0.0f) {
            damage = (float) TinyBeeModule.BASE_ATTACK_DAMAGE;
        }
        boolean hurt = target.hurt(bee.damageSources().sting(bee), damage);
        if (hurt) {
            if (target instanceof LivingEntity living) {
                int poisonTicks = computePoisonDurationTicks(bee.level().getDifficulty());
                if (poisonTicks > 0) {
                    BYPASS_UNDEAD_POISON.set(true);
                    try {
                        living.addEffect(
                                new MobEffectInstance(MobEffects.POISON, poisonTicks, POISON_AMPLIFIER),
                                bee
                        );
                    } finally {
                        BYPASS_UNDEAD_POISON.set(false);
                    }
                }
            }
            bee.playSound(SoundEvents.BEE_STING, 0.9f, 1.55f);
        }
        return hurt;
    }

    public static boolean isMobTinyBee(Mob mob) {
        return mob instanceof IsDeathMobData data && TinyBeeModule.ID.equals(data.isdeath$getModuleId());
    }
}
