package io.github.volodimirroskosnij.isdeath.module.cat.freak;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Server-side controller for {@link FreakCatModule}'s disguised state, proximity trigger,
 * 5-phase invulnerable execution cutscene
 * ({@code RISING -> APPROACHING -> FLIPPING -> RIPPING -> RETURNING}),
 * bipedal sprint-up, upright hoist, sideways {@code 90°} flip, instant lethal rip-kill, and safe cleanup.
 */
public final class FreakCatController {

    private static final ThreadLocal<Integer> DELIVERING_RIP_KILL_CAT_ID = new ThreadLocal<>();

    private FreakCatController() {
    }

    public static boolean isMobFreakCat(@Nullable Mob mob) {
        return mob instanceof IsDeathMobData data && FreakCatModule.ID.equals(data.isdeath$getModuleId());
    }

    static FreakCatRuntimeState getOrCreateRuntimeState(Cat cat) {
        if (cat instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof FreakCatRuntimeState existing) {
                return existing;
            }
            FreakCatRuntimeState created = new FreakCatRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new FreakCatRuntimeState();
    }

    public static boolean isDeliveringRipKill(Cat cat) {
        Integer id = DELIVERING_RIP_KILL_CAT_ID.get();
        return id != null && id == cat.getId();
    }

    public static boolean isAnyDeliveringRipKill() {
        return DELIVERING_RIP_KILL_CAT_ID.get() != null;
    }

    public static boolean isValidVictim(Cat cat, @Nullable LivingEntity candidate) {
        if (candidate == null || candidate == cat || !candidate.isAlive() || candidate.isRemoved()) {
            return false;
        }
        if (candidate instanceof ArmorStand || candidate instanceof EnderDragon || candidate.isInvulnerable()) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (FreakCatVictimTracker.isVictimGrabbed(candidate)) {
            return false;
        }
        if (candidate instanceof Cat otherCat && FreakCatModule.isInCutscene(otherCat)) {
            return false;
        }
        if (SilenceCreeperModule.isSilenceCreeper(candidate)) {
            return false;
        }
        if (PhantomChickenManager.isPhantom(candidate)) {
            return false;
        }
        return true;
    }

    /**
     * Intercepts lethal damage from any valid living killer (melee, arrows, tridents, mob attacks, etc.)
     * so the dying Freak Cat leaps/unfolds in a final invulnerable revenge cutscene, rips its killer in
     * half, and then finally collapses dead. Void, {@code /kill}, Creative/Spectator, and environmental
     * deaths bypass revenge and kill the cat normally.
     */
    public static boolean tryInterceptDeathForRevenge(Cat cat, @Nullable DamageSource source) {
        if (!(cat.level() instanceof ServerLevel level)
                || source == null
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        FreakCatRuntimeState runtime = getOrCreateRuntimeState(cat);
        if (runtime.revengeDeathTriggered || runtime.phase != FreakCatPhase.DISGUISED) {
            return false;
        }
        LivingEntity killer = resolveLivingKiller(source);
        if (!isValidVictim(cat, killer)) {
            return false;
        }

        runtime.revengeDeathTriggered = true;
        runtime.dieAfterCutscene = true;
        runtime.pendingDeathSource = source;
        cat.setHealth(1.0f);
        cat.clearFire();

        // If killed from afar (e.g. bow/crossbow/trident), lunge right in front of the killer!
        if (cat.distanceToSqr(killer) > FreakCatMath.TRIGGER_RANGE * FreakCatMath.TRIGGER_RANGE) {
            Vec3 lungeSpot = findRevengeTeleportSpot(level, killer);
            cat.teleportTo(lungeSpot.x, lungeSpot.y, lungeSpot.z);
        }

        startCutscene(level, cat, runtime, killer);
        return true;
    }

    @Nullable
    private static LivingEntity resolveLivingKiller(DamageSource source) {
        Entity primary = source.getEntity();
        if (primary instanceof LivingEntity living) {
            return living;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity living) {
            return living;
        }
        if (direct instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity owner) {
            return owner;
        }
        return null;
    }

    private static Vec3 findRevengeTeleportSpot(ServerLevel level, LivingEntity killer) {
        double baseAngle = Math.toRadians(killer.getYRot()) + Math.PI * 0.5;
        double[] angleOffsets = {
                0.0, Math.PI * 0.25, -Math.PI * 0.25, Math.PI * 0.5, -Math.PI * 0.5,
                Math.PI * 0.75, -Math.PI * 0.75, Math.PI
        };
        double[] distances = {2.2, 1.4};
        for (double dist : distances) {
            for (double off : angleOffsets) {
                double angle = baseAngle + off;
                Vec3 candidate = new Vec3(
                        killer.getX() + Math.cos(angle) * dist,
                        killer.getY(),
                        killer.getZ() + Math.sin(angle) * dist
                );
                if (isPassableStep(level, candidate)) {
                    return candidate;
                }
            }
        }
        return killer.position();
    }

    public static void onAttach(Cat cat, CompoundTag state, boolean initialSpawn) {
        cat.setTame(false);
        cat.setOrderedToSit(false);
        cat.setLying(false);
        FreakCatRuntimeState runtime = getOrCreateRuntimeState(cat);
        runtime.phase = FreakCatPhase.DISGUISED;
        runtime.phaseTicks = 0;
        syncState(cat, runtime);
    }

    public static void tick(Cat cat, CompoundTag state) {
        if (!(cat.level() instanceof ServerLevel level) || !cat.isAlive()) {
            return;
        }

        if (cat.isTame()) {
            cat.setTame(false);
        }
        if (cat.isOrderedToSit()) {
            cat.setOrderedToSit(false);
        }
        if (cat.isLying()) {
            cat.setLying(false);
        }

        FreakCatRuntimeState runtime = getOrCreateRuntimeState(cat);
        if (runtime.phase == FreakCatPhase.DISGUISED) {
            tickDisguised(level, cat, runtime);
        } else {
            tickCutscene(level, cat, runtime);
        }
    }

    private static void tickDisguised(ServerLevel level, Cat cat, FreakCatRuntimeState runtime) {
        if (runtime.cooldownTicks > 0) {
            runtime.cooldownTicks--;
            return;
        }

        LivingEntity target = findNearestTriggerVictim(level, cat);
        if (target != null) {
            startCutscene(level, cat, runtime, target);
        }
    }

    @Nullable
    public static LivingEntity findNearestTriggerVictim(ServerLevel level, Cat cat) {
        AABB searchBox = cat.getBoundingBox().inflate(FreakCatMath.TRIGGER_RANGE + 1.0);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                entity -> {
                    if (!isValidVictim(cat, entity)) {
                        return false;
                    }
                    double effectiveReach = FreakCatMath.TRIGGER_RANGE + entity.getBbWidth() * 0.5;
                    return entity.distanceToSqr(cat) <= effectiveReach * effectiveReach;
                }
        );
        LivingEntity best = null;
        double bestDistSqr = Double.POSITIVE_INFINITY;
        for (LivingEntity candidate : candidates) {
            double distSqr = candidate.distanceToSqr(cat);
            if (distSqr < bestDistSqr) {
                bestDistSqr = distSqr;
                best = candidate;
            }
        }
        return best;
    }

    public static void startCutscene(
            ServerLevel level,
            Cat cat,
            FreakCatRuntimeState runtime,
            LivingEntity victim
    ) {
        if (cat.isPassenger()) {
            cat.stopRiding();
        }
        Vec3 catPos = cat.position();
        Vec3 victimPos = victim.position();
        float yaw = FreakCatMath.computeYawToTarget(victimPos.x - catPos.x, victimPos.z - catPos.z);

        runtime.phase = FreakCatPhase.RISING;
        runtime.phaseTicks = 0;
        runtime.lockedYaw = yaw;
        runtime.catStartPos = catPos;
        runtime.anchorPos = catPos;
        runtime.victimStartPos = victimPos;
        runtime.grabStandPos = FreakCatMath.computeGrabStandPosition(catPos, victimPos, yaw);
        runtime.victim = victim;
        runtime.victimUuid = victim.getUUID();
        runtime.victimPrevNoGravity = victim.isNoGravity();
        runtime.victimPrevNoAi = victim instanceof Mob victimMob && victimMob.isNoAi();
        runtime.snapFxPlayed = false;
        runtime.killExecuted = false;

        cat.getNavigation().stop();
        cat.setDeltaMovement(Vec3.ZERO);
        lockCatOrientation(cat, runtime.lockedYaw);

        FreakCatVictimTracker.registerServerGrab(cat, victim);
        freezeAndPinVictim(cat, runtime, victim, 0.0f);
        syncState(cat, runtime);
        cat.refreshDimensions();

        level.playSound(null, cat.getX(), cat.getY() + 1.0, cat.getZ(),
                SoundEvents.CAT_HISS, SoundSource.HOSTILE, 1.15f, 0.55f);
        level.playSound(null, cat.getX(), cat.getY() + 0.8, cat.getZ(),
                SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 0.95f, 0.65f);
    }

    private static void tickCutscene(ServerLevel level, Cat cat, FreakCatRuntimeState runtime) {
        cat.getNavigation().stop();
        cat.setDeltaMovement(Vec3.ZERO);
        lockCatOrientation(cat, runtime.lockedYaw);

        int duration = runtime.phase.getDurationTicks();
        float progress = duration > 1
                ? Math.min(1.0f, (float) runtime.phaseTicks / (float) (duration - 1))
                : 1.0f;

        if (runtime.phase == FreakCatPhase.RETURNING) {
            keepCatAnchored(cat, runtime);
            runtime.phaseTicks++;
            if (runtime.phaseTicks >= FreakCatPhase.RETURNING.getDurationTicks()) {
                finishCutscene(cat, runtime);
                return;
            }
            syncState(cat, runtime);
            return;
        }

        LivingEntity victim = resolveActiveVictim(level, runtime);
        if (!runtime.killExecuted && (victim == null || !victim.isAlive() || victim.isRemoved())) {
            releaseVictim(cat, runtime);
            if (runtime.dieAfterCutscene) {
                finalizeRevengeDeath(level, cat, runtime);
            } else {
                transitionToReturning(cat, runtime);
            }
            return;
        }

        if (runtime.phase == FreakCatPhase.RISING) {
            keepCatAnchored(cat, runtime);
            if (runtime.phaseTicks == 10 || runtime.phaseTicks == 18) {
                level.playSound(null, cat.getX(), cat.getY() + 1.2, cat.getZ(),
                        SoundEvents.BONE_BLOCK_STEP, SoundSource.HOSTILE, 0.85f, 0.55f);
            }
        } else if (runtime.phase == FreakCatPhase.APPROACHING) {
            tickApproachingMovement(level, cat, runtime, progress);
        } else {
            keepCatAnchored(cat, runtime);
        }

        if (!runtime.killExecuted && victim != null) {
            freezeAndPinVictim(cat, runtime, victim, progress);
        }

        if (runtime.phase == FreakCatPhase.RIPPING) {
            handleRippingPhaseFxAndKill(level, cat, runtime, victim);
        }

        runtime.phaseTicks++;
        if (runtime.phaseTicks >= duration) {
            advanceCutscenePhase(level, cat, runtime);
        }
        syncState(cat, runtime);
    }

    private static void tickApproachingMovement(
            ServerLevel level,
            Cat cat,
            FreakCatRuntimeState runtime,
            float progress
    ) {
        if (runtime.catStartPos == null || runtime.grabStandPos == null) {
            keepCatAnchored(cat, runtime);
            return;
        }
        if (runtime.phaseTicks <= FreakCatMath.APPROACH_RUN_TICKS) {
            Vec3 desired = FreakCatMath.computeCatApproachPosition(
                    runtime.catStartPos, runtime.grabStandPos, progress);
            if (isPassableStep(level, desired)) {
                cat.setPos(desired.x, desired.y, desired.z);
                runtime.anchorPos = desired;
            }
            if (runtime.phaseTicks == 3 || runtime.phaseTicks == 8) {
                level.playSound(null, cat.getX(), cat.getY(), cat.getZ(),
                        SoundEvents.WARDEN_STEP, SoundSource.HOSTILE, 0.55f, 1.35f);
            }
        } else {
            keepCatAnchored(cat, runtime);
            if (runtime.phaseTicks == FreakCatMath.APPROACH_RUN_TICKS + 1) {
                level.playSound(null, cat.getX(), cat.getY() + 1.2, cat.getZ(),
                        SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.80f, 1.20f);
            }
        }
    }

    private static boolean isPassableStep(ServerLevel level, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos.x, pos.y + 0.1, pos.z);
        BlockPos body = feet.above();
        return level.isLoaded(feet)
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(body).getCollisionShape(level, body).isEmpty();
    }

    private static void keepCatAnchored(Cat cat, FreakCatRuntimeState runtime) {
        if (runtime.anchorPos != null && cat.position().distanceToSqr(runtime.anchorPos) > 0.0025) {
            cat.setPos(runtime.anchorPos.x, runtime.anchorPos.y, runtime.anchorPos.z);
        }
    }

    private static void handleRippingPhaseFxAndKill(
            ServerLevel level,
            Cat cat,
            FreakCatRuntimeState runtime,
            @Nullable LivingEntity victim
    ) {
        Vec3 baseCatPos = runtime.anchorPos != null ? runtime.anchorPos : cat.position();
        Vec3 victimStart = runtime.victimStartPos != null ? runtime.victimStartPos : baseCatPos;

        if (runtime.phaseTicks == 6 || runtime.phaseTicks == 12) {
            Vec3 seam = FreakCatMath.computeVictimPinPosition(
                    baseCatPos, victimStart, runtime.lockedYaw, FreakCatPhase.RIPPING, 0.4f);
            level.sendParticles(ParticleTypes.CRIT, seam.x, seam.y + 0.45, seam.z, 6, 0.28, 0.22, 0.28, 0.08);
            level.playSound(null, seam.x, seam.y, seam.z,
                    SoundEvents.BONE_BLOCK_STEP, SoundSource.HOSTILE, 0.90f, 0.60f);
        }

        if (!runtime.snapFxPlayed && runtime.phaseTicks >= FreakCatMath.RIP_SNAP_TICK) {
            runtime.snapFxPlayed = true;
            Vec3 seam = FreakCatMath.computeVictimPinPosition(
                    baseCatPos, victimStart, runtime.lockedYaw, FreakCatPhase.RIPPING, FreakCatMath.RIP_SNAP_PROGRESS);
            level.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                    seam.x, seam.y + 0.45, seam.z,
                    28, 0.48, 0.28, 0.48, 0.18
            );
            level.sendParticles(ParticleTypes.CRIT, seam.x, seam.y + 0.45, seam.z, 16, 0.45, 0.30, 0.45, 0.24);
            level.sendParticles(ParticleTypes.POOF, seam.x, seam.y + 0.45, seam.z, 10, 0.35, 0.25, 0.35, 0.05);
            level.playSound(null, seam.x, seam.y, seam.z,
                    SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.05f, 1.35f);
            level.playSound(null, seam.x, seam.y, seam.z,
                    SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.15f, 0.68f);
            level.playSound(null, cat.getX(), cat.getY() + 1.5, cat.getZ(),
                    SoundEvents.CAT_DEATH, SoundSource.HOSTILE, 1.0f, 0.42f);
        }

        if (!runtime.killExecuted && runtime.phaseTicks >= FreakCatMath.RIP_KILL_TICK) {
            runtime.killExecuted = true;
            if (victim != null && victim.isAlive() && !victim.isRemoved()) {
                executeInstantRipKill(level, cat, runtime, victim);
            }
            releaseVictim(cat, runtime);
        }
    }

    private static void executeInstantRipKill(
            ServerLevel level,
            Cat cat,
            FreakCatRuntimeState runtime,
            LivingEntity victim
    ) {
        restoreVictimControlFlags(runtime, victim);
        DELIVERING_RIP_KILL_CAT_ID.set(cat.getId());
        try {
            victim.invulnerableTime = 0;
            boolean hurt = victim.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
            if ((!hurt || victim.isAlive()) && victim.isAlive() && !victim.isRemoved()) {
                victim.kill();
            }
        } finally {
            DELIVERING_RIP_KILL_CAT_ID.remove();
        }
    }

    private static void advanceCutscenePhase(ServerLevel level, Cat cat, FreakCatRuntimeState runtime) {
        if (runtime.phase == FreakCatPhase.RISING) {
            runtime.phase = FreakCatPhase.APPROACHING;
            runtime.phaseTicks = 0;
            level.playSound(null, cat.getX(), cat.getY() + 1.4, cat.getZ(),
                    SoundEvents.CAT_HISS, SoundSource.HOSTILE, 1.0f, 0.50f);
        } else if (runtime.phase == FreakCatPhase.APPROACHING) {
            runtime.phase = FreakCatPhase.FLIPPING;
            runtime.phaseTicks = 0;
            level.playSound(null, cat.getX(), cat.getY() + 1.3, cat.getZ(),
                    SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 0.85f, 0.85f);
        } else if (runtime.phase == FreakCatPhase.FLIPPING) {
            runtime.phase = FreakCatPhase.RIPPING;
            runtime.phaseTicks = 0;
            level.playSound(null, cat.getX(), cat.getY() + 1.5, cat.getZ(),
                    SoundEvents.CAT_HISS, SoundSource.HOSTILE, 1.25f, 0.42f);
        } else if (runtime.phase == FreakCatPhase.RIPPING) {
            releaseVictim(cat, runtime);
            if (runtime.dieAfterCutscene) {
                finalizeRevengeDeath(level, cat, runtime);
            } else {
                transitionToReturning(cat, runtime);
            }
        }
    }

    private static void finalizeRevengeDeath(ServerLevel level, Cat cat, FreakCatRuntimeState runtime) {
        releaseVictim(cat, runtime);
        runtime.phase = FreakCatPhase.DISGUISED;
        runtime.phaseTicks = 0;
        runtime.dieAfterCutscene = false;
        DamageSource deathSource = runtime.pendingDeathSource != null
                ? runtime.pendingDeathSource
                : level.damageSources().generic();
        runtime.pendingDeathSource = null;
        runtime.anchorPos = null;
        runtime.catStartPos = null;
        runtime.grabStandPos = null;
        runtime.victimStartPos = null;
        syncState(cat, runtime);
        cat.refreshDimensions();
        cat.setHealth(0.0f);
        cat.die(deathSource);
        level.broadcastEntityEvent(cat, (byte) 3);
    }

    private static void transitionToReturning(Cat cat, FreakCatRuntimeState runtime) {
        runtime.phase = FreakCatPhase.RETURNING;
        runtime.phaseTicks = 0;
        syncState(cat, runtime);
    }

    private static void finishCutscene(Cat cat, FreakCatRuntimeState runtime) {
        releaseVictim(cat, runtime);
        runtime.phase = FreakCatPhase.DISGUISED;
        runtime.phaseTicks = 0;
        runtime.cooldownTicks = FreakCatMath.POST_SCENE_COOLDOWN_TICKS;
        runtime.anchorPos = null;
        runtime.catStartPos = null;
        runtime.grabStandPos = null;
        runtime.victimStartPos = null;
        runtime.snapFxPlayed = false;
        runtime.killExecuted = false;
        syncState(cat, runtime);
        cat.refreshDimensions();
    }

    public static void onCleanup(Cat cat) {
        if (cat instanceof IsDeathMobData data
                && data.isdeath$getRuntimeData() instanceof FreakCatRuntimeState runtime) {
            releaseVictim(cat, runtime);
            runtime.phase = FreakCatPhase.DISGUISED;
            runtime.phaseTicks = 0;
            syncState(cat, runtime);
        }
    }

    private static void freezeAndPinVictim(
            Cat cat,
            FreakCatRuntimeState runtime,
            LivingEntity victim,
            float progress
    ) {
        Vec3 baseCatPos = runtime.anchorPos != null ? runtime.anchorPos : cat.position();
        Vec3 victimStart = runtime.victimStartPos != null ? runtime.victimStartPos : victim.position();
        Vec3 pinPos = FreakCatMath.computeVictimPinPosition(
                baseCatPos, victimStart, runtime.lockedYaw, runtime.phase, progress);
        float faceCatYaw = runtime.lockedYaw + 180.0f;

        victim.setNoGravity(true);
        victim.setDeltaMovement(Vec3.ZERO);
        victim.fallDistance = 0.0f;

        if (victim instanceof Mob victimMob) {
            victimMob.getNavigation().stop();
            victimMob.setTarget(null);
            victimMob.setNoAi(true);
            if (victimMob instanceof Creeper creeper) {
                creeper.setSwellDir(-1);
            }
            victimMob.setPos(pinPos.x, pinPos.y, pinPos.z);
            victimMob.setYRot(faceCatYaw);
            victimMob.setYBodyRot(faceCatYaw);
            victimMob.setYHeadRot(faceCatYaw);
        } else if (victim instanceof ServerPlayer serverPlayer) {
            if (serverPlayer.position().distanceToSqr(pinPos) > 0.04 || runtime.phaseTicks % 2 == 0) {
                serverPlayer.connection.teleport(pinPos.x, pinPos.y, pinPos.z, faceCatYaw, 0.0f);
            }
        } else {
            victim.setPos(pinPos.x, pinPos.y, pinPos.z);
            victim.setYRot(faceCatYaw);
            victim.setYBodyRot(faceCatYaw);
            victim.setYHeadRot(faceCatYaw);
        }
    }

    private static void releaseVictim(Cat cat, FreakCatRuntimeState runtime) {
        LivingEntity victim = runtime.victim;
        if (victim != null) {
            FreakCatVictimTracker.unregisterServerGrab(cat.level(), victim.getId(), cat);
            if (victim.isAlive() && !victim.isRemoved()) {
                restoreVictimControlFlags(runtime, victim);
            }
        }
        runtime.victim = null;
        runtime.victimUuid = null;
    }

    private static void restoreVictimControlFlags(FreakCatRuntimeState runtime, LivingEntity victim) {
        victim.setNoGravity(runtime.victimPrevNoGravity);
        if (victim instanceof Mob victimMob) {
            victimMob.setNoAi(runtime.victimPrevNoAi);
        }
    }

    @Nullable
    private static LivingEntity resolveActiveVictim(ServerLevel level, FreakCatRuntimeState runtime) {
        if (runtime.victim != null && !runtime.victim.isRemoved() && runtime.victim.level() == level) {
            return runtime.victim;
        }
        if (runtime.victimUuid != null && level.getEntity(runtime.victimUuid) instanceof LivingEntity found) {
            runtime.victim = found;
            return found;
        }
        return null;
    }

    private static void lockCatOrientation(Cat cat, float yaw) {
        cat.setYRot(yaw);
        cat.yRotO = yaw;
        cat.setYBodyRot(yaw);
        cat.yBodyRotO = yaw;
        cat.setYHeadRot(yaw);
        cat.yHeadRotO = yaw;
        cat.setXRot(0.0f);
    }

    private static void syncState(Cat cat, FreakCatRuntimeState runtime) {
        if (cat instanceof IsDeathMobData data) {
            byte flags = FreakCatMath.packActionFlags(runtime.phase, runtime.phaseTicks);
            data.isdeath$setActionFlags(flags);
            int victimId = (runtime.phase.isCutscene()
                    && runtime.phase != FreakCatPhase.RETURNING
                    && !runtime.killExecuted
                    && runtime.victim != null)
                    ? runtime.victim.getId()
                    : 0;
            data.isdeath$setModuleInt(victimId);
        }
    }
}
