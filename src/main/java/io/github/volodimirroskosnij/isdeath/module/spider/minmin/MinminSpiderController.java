package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import io.github.volodimirroskosnij.isdeath.mixin.LivingEntityAccessor;
import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Core lifecycle, fluid avoidance, zero-damage lethal poison bite, horde spawn, and animation flag
 * controller for the {@code minmin} Cave Spider module.
 */
public final class MinminSpiderController {

    static final String TAG_HORDE_ID = "hordeId";
    static final String TAG_HORDE_TARGET_SIZE = "hordeTargetSize";
    static final String TAG_PENDING_HORDE_SPAWN = "pendingHordeSpawn";
    static final String TAG_HORDE_INITIALIZED = "hordeInitialized";
    static final String TAG_HAS_NEST = "hasNest";
    static final String TAG_NEST_X = "nestX";
    static final String TAG_NEST_Y = "nestY";
    static final String TAG_NEST_Z = "nestZ";

    private static final DustParticleOptions TINY_VENOM_DUST =
            new DustParticleOptions(new Vector3f(0.18f, 0.94f, 0.42f), 0.35f);

    private static final ThreadLocal<Boolean> BYPASS_POISON_IMMUNITY =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final ThreadLocal<Boolean> SUPPRESS_BITE_KNOCKBACK =
            ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static volatile boolean activeBiteKnockbackSuppression;

    private MinminSpiderController() {
    }

    public static boolean isBypassingPoisonImmunity() {
        return Boolean.TRUE.equals(BYPASS_POISON_IMMUNITY.get());
    }

    public static boolean isSuppressingBiteKnockback() {
        return activeBiteKnockbackSuppression && Boolean.TRUE.equals(SUPPRESS_BITE_KNOCKBACK.get());
    }

    public static boolean isMobMinminSpider(Mob mob) {
        return mob instanceof CaveSpider
                && mob instanceof IsDeathMobData data
                && MinminSpiderModule.ID.equals(data.isdeath$getModuleId());
    }

    /**
     * Pre-configures an exact horde size ({@code 5..30}) before spawning (used by {@code /isdeath spawn} and tests).
     */
    public static void preConfigureExplicitHordeSize(CaveSpider spider, int explicitHordeSize) {
        if (spider instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            int clamped = MinminSpiderMath.clampHordeSize(explicitHordeSize);
            state.putInt(TAG_HORDE_TARGET_SIZE, clamped);
            if (!state.hasUUID(TAG_HORDE_ID)) {
                state.putUUID(TAG_HORDE_ID, UUID.randomUUID());
            }
            state.putBoolean(TAG_PENDING_HORDE_SPAWN, true);
            state.putBoolean(TAG_HORDE_INITIALIZED, true);
        }
    }

    /**
     * Pre-configures a single standalone member with a specific horde ID &amp; target size without spawning siblings.
     */
    public static void preConfigureSingleMemberForTests(CaveSpider spider, UUID hordeId, int targetSize) {
        if (spider instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            state.putUUID(TAG_HORDE_ID, hordeId);
            state.putInt(TAG_HORDE_TARGET_SIZE, MinminSpiderMath.clampHordeSize(targetSize));
            state.putBoolean(TAG_PENDING_HORDE_SPAWN, false);
            state.putBoolean(TAG_HORDE_INITIALIZED, true);
        }
    }

    static MinminRuntimeState getOrCreateState(CaveSpider spider) {
        if (spider instanceof IsDeathMobData data) {
            Object existing = data.isdeath$getRuntimeData();
            if (existing instanceof MinminRuntimeState runtime) {
                return runtime;
            }
            MinminRuntimeState created = new MinminRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new MinminRuntimeState();
    }

    @Nullable
    public static UUID getHordeId(CaveSpider spider) {
        MinminRuntimeState runtime = getOrCreateState(spider);
        if (runtime.hordeId != null) {
            return runtime.hordeId;
        }
        if (spider instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            if (state.hasUUID(TAG_HORDE_ID)) {
                runtime.hordeId = state.getUUID(TAG_HORDE_ID);
                return runtime.hordeId;
            }
        }
        return null;
    }

    public static int getHordeTargetSize(CaveSpider spider) {
        MinminRuntimeState runtime = getOrCreateState(spider);
        if (spider instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            if (state.contains(TAG_HORDE_TARGET_SIZE)) {
                runtime.hordeTargetSize = MinminSpiderMath.clampHordeSize(state.getInt(TAG_HORDE_TARGET_SIZE));
            }
        }
        return runtime.hordeTargetSize;
    }

    public static void onAttach(CaveSpider spider, CompoundTag state, boolean initialSpawn) {
        spider.setPathfindingMalus(BlockPathTypes.WATER, -1.0f);
        spider.setPathfindingMalus(BlockPathTypes.WATER_BORDER, -1.0f);
        spider.setPathfindingMalus(BlockPathTypes.LAVA, -1.0f);
        spider.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, -1.0f);
        spider.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0f);

        MinminRuntimeState runtime = getOrCreateState(spider);
        if (!state.getBoolean(TAG_HORDE_INITIALIZED)) {
            UUID hordeId = state.hasUUID(TAG_HORDE_ID) ? state.getUUID(TAG_HORDE_ID) : UUID.randomUUID();
            int targetSize = state.contains(TAG_HORDE_TARGET_SIZE)
                    ? MinminSpiderMath.clampHordeSize(state.getInt(TAG_HORDE_TARGET_SIZE))
                    : MinminSpiderMath.rollHordeSize(spider.getRandom());
            state.putUUID(TAG_HORDE_ID, hordeId);
            state.putInt(TAG_HORDE_TARGET_SIZE, targetSize);
            state.putBoolean(TAG_HORDE_INITIALIZED, true);
            state.putBoolean(TAG_PENDING_HORDE_SPAWN, initialSpawn);
        }

        runtime.hordeId = state.getUUID(TAG_HORDE_ID);
        runtime.hordeTargetSize = MinminSpiderMath.clampHordeSize(state.getInt(TAG_HORDE_TARGET_SIZE));
        runtime.pendingHordeSpawn = state.getBoolean(TAG_PENDING_HORDE_SPAWN);
        BlockPos savedNest = readNestFromTag(state);

        if (spider.level() instanceof ServerLevel level && !runtime.registered) {
            runtime.hordeRef = MinminHordeManager.register(
                    level, spider, runtime.hordeId, runtime.hordeTargetSize, savedNest);
            runtime.registered = true;
        }
        syncActionFlags(spider, runtime);
    }

    public static void onBeforeSave(CaveSpider spider, CompoundTag state) {
        if (spider.level() instanceof ServerLevel level) {
            MinminRuntimeState runtime = getOrCreateState(spider);
            BlockPos nest = MinminHordeManager.getBoundNest(level, runtime, level.getGameTime());
            if (nest != null) {
                writeNestToTag(state, nest);
            } else {
                clearNestFromTag(state);
            }
        }
    }

    @Nullable
    public static BlockPos getNestPos(CaveSpider spider) {
        if (spider.level() instanceof ServerLevel level) {
            MinminRuntimeState runtime = getOrCreateState(spider);
            return MinminHordeManager.getBoundNest(level, runtime, level.getGameTime());
        }
        return null;
    }

    static void writeNestToTag(CompoundTag state, BlockPos nest) {
        state.putBoolean(TAG_HAS_NEST, true);
        state.putInt(TAG_NEST_X, nest.getX());
        state.putInt(TAG_NEST_Y, nest.getY());
        state.putInt(TAG_NEST_Z, nest.getZ());
    }

    private static void clearNestFromTag(CompoundTag state) {
        state.remove(TAG_HAS_NEST);
        state.remove(TAG_NEST_X);
        state.remove(TAG_NEST_Y);
        state.remove(TAG_NEST_Z);
    }

    @Nullable
    private static BlockPos readNestFromTag(CompoundTag state) {
        if (!state.getBoolean(TAG_HAS_NEST)) {
            return null;
        }
        return new BlockPos(state.getInt(TAG_NEST_X), state.getInt(TAG_NEST_Y), state.getInt(TAG_NEST_Z));
    }

    public static void tick(CaveSpider spider, CompoundTag state) {
        if (!(spider.level() instanceof ServerLevel level) || !spider.isAlive()) {
            return;
        }
        MinminRuntimeState runtime = getOrCreateState(spider);
        if (runtime.hordeId == null) {
            onAttach(spider, state, false);
        } else if (!runtime.registered) {
            runtime.hordeRef = MinminHordeManager.register(
                    level, spider, runtime.hordeId, runtime.hordeTargetSize, readNestFromTag(state));
            runtime.registered = true;
        }

        // Complete initial horde spawn safely on first live server tick (cached boolean avoids per-tick NBT lookup!)
        if (runtime.pendingHordeSpawn) {
            runtime.pendingHordeSpawn = false;
            state.putBoolean(TAG_PENDING_HORDE_SPAWN, false);
            spawnInitialHordeSiblings(level, spider, runtime, runtime.hordeId, runtime.hordeTargetSize);
        }

        if (spider.getHealth() > (float) MinminSpiderMath.MAX_HEALTH) {
            spider.setHealth((float) MinminSpiderMath.MAX_HEALTH);
        }

        // Escape water or lava immediately if knocked/pushed in
        if (spider.isInWater() || spider.isInLava()) {
            steerOutOfFluid(level, spider, runtime);
        }

        // Full 3D free crawling inside cobwebs (up, down, sideways, suspended in hanging webs with zero gravity!)
        if (isInsideCobweb(level, spider, runtime.scratchPos)) {
            if (!spider.isNoGravity()) {
                spider.setNoGravity(true);
            }
            handleFreeCobwebCrawling(spider, runtime);
        } else if (spider.isNoGravity()) {
            spider.setNoGravity(false);
        }

        // Automatic cobweb nest binding & 4-second replenishment directly from the nest cobweb
        // (runs once per horde on the leader — no need for spiders to pile onto ceiling cobwebs!)
        if (((spider.tickCount + spider.getId()) & 7) == 0 && runtime.hordeId != null) {
            long gameTime = level.getGameTime();
            MinminHordeManager.HordeRecord horde = MinminHordeManager.getAndRefreshHorde(level, runtime, gameTime);
            if (horde != null) {
                MinminHordeManager.tickAutomaticNestReplenishment(level, horde, spider, gameTime);
            }
        }

        syncActionFlags(spider, runtime);
    }

    public static void onCleanup(CaveSpider spider) {
        if (spider.isNoGravity()) {
            spider.setNoGravity(false);
        }
        if (spider.level() instanceof ServerLevel level) {
            UUID hordeId = getHordeId(spider);
            MinminHordeManager.unregister(level, spider, hordeId);
            MinminRuntimeState runtime = getOrCreateState(spider);
            runtime.registered = false;
            runtime.hordeRef = null;
        }
    }

    /**
     * Executes a point-blank {@code 0.1}-damage, zero-knockback, zero-invulnerability-tick venomous
     * bite that applies 4 seconds (80 ticks) of lethal basic Poison I — bypassing both spider and
     * undead poison immunities — with quiet bite audio and tiny venom dust particles.
     */
    public static boolean executeMinminBite(CaveSpider attacker, Entity target) {
        if (!(target instanceof LivingEntity living) || !isValidEnemy(attacker, living)) {
            return false;
        }
        if (!(attacker.level() instanceof ServerLevel level)) {
            return false;
        }

        // Deal 0.1 melee damage via vanilla's silent-delta branch (invulnerableTime=20, lastHurt=0.0f):
        // - Executes full armor/shield/resistance/totem/death attribution in actuallyHurt()
        // - Sets flag1=false inside LivingEntity.hurt(), completely skipping:
        //   * hurtTime / hurtDuration (ZERO screen shake / camera vibration on players & mobs!)
        //   * level.broadcastDamageEvent() (ZERO ClientboundDamageEventPacket shake!)
        //   * markHurt() / hurtMarked (ZERO ClientboundSetEntityMotionPacket rubber-band!)
        //   * knockback() & indicateDamage() (ZERO knockback & ZERO directional tilt!)
        //   * playHurtSound() (ZERO loud vanilla hurt spam!)
        // - Restores exact previous invulnerableTime & lastHurt so ZERO invulnerability ticks are added!
        int prevInvuln = living.invulnerableTime;
        float prevLastHurt = ((LivingEntityAccessor) living).isdeath$getLastHurt();
        boolean prevHurtMarked = living.hurtMarked;
        boolean hurtSuccess;
        SUPPRESS_BITE_KNOCKBACK.set(Boolean.TRUE);
        activeBiteKnockbackSuppression = true;
        try {
            living.invulnerableTime = 20;
            ((LivingEntityAccessor) living).isdeath$setLastHurt(0.0f);
            hurtSuccess = living.hurt(
                    attacker.damageSources().mobAttack(attacker),
                    MinminSpiderMath.BITE_DAMAGE
            );
        } finally {
            activeBiteKnockbackSuppression = false;
            SUPPRESS_BITE_KNOCKBACK.remove();
            living.invulnerableTime = prevInvuln;
            ((LivingEntityAccessor) living).isdeath$setLastHurt(prevLastHurt);
            if (!prevHurtMarked) {
                living.hurtMarked = false;
            }
        }
        if (!hurtSuccess) {
            return false;
        }

        MinminRuntimeState runtime = getOrCreateState(attacker);
        runtime.biteAnimUntilTick = attacker.tickCount + MinminSpiderMath.BITE_ANIM_TICKS;
        runtime.nextBiteTick = attacker.tickCount + MinminSpiderMath.BITE_COOLDOWN_TICKS;

        boolean needsRefresh = true;
        if (living.isAlive()) {
            if (living instanceof IsDeathLivingData livingData) {
                livingData.isdeath$setLethalPoisonTicks(MinminSpiderMath.LETHAL_POISON_GRACE_TICKS);
            }

            MobEffectInstance existingPoison = living.getEffect(MobEffects.POISON);
            needsRefresh = existingPoison == null
                    || existingPoison.getDuration() <= MinminSpiderMath.POISON_REFRESH_THRESHOLD_TICKS;
            if (needsRefresh) {
                BYPASS_POISON_IMMUNITY.set(Boolean.TRUE);
                try {
                    living.addEffect(
                            new MobEffectInstance(
                                    MobEffects.POISON,
                                    MinminSpiderMath.POISON_DURATION_TICKS,
                                    MinminSpiderMath.POISON_AMPLIFIER,
                                    false,
                                    true,
                                    true
                            ),
                            attacker
                    );
                } finally {
                    BYPASS_POISON_IMMUNITY.remove();
                }
            }
        }

        // Emit quiet audio + tiny venom dust always on poison application/refresh, and throttled
        // 1-in-4 on rapid swarm re-bites so 30 spiders swarming 1 mob never flood client packets.
        if (needsRefresh || attacker.getRandom().nextInt(4) == 0) {
            level.playSound(
                    null,
                    attacker.getX(),
                    attacker.getY(),
                    attacker.getZ(),
                    SoundEvents.SILVERFISH_STEP,
                    SoundSource.HOSTILE,
                    0.22f,
                    1.90f + attacker.getRandom().nextFloat() * 0.25f
            );
            level.sendParticles(
                    TINY_VENOM_DUST,
                    living.getX(),
                    living.getY() + Math.min(0.45, living.getBbHeight() * 0.45),
                    living.getZ(),
                    3,
                    0.12,
                    0.10,
                    0.12,
                    0.01
            );
        }
        syncActionFlags(attacker, runtime);
        return true;
    }

    /**
     * Returns {@code true} if {@code candidate} is a valid attack target for a {@code minmin} spider:
     * attacks EVERY living creature (including other spiders &amp; vanilla/stub cave spiders),
     * NEVER attacks any {@code minmin} spider, peaceful/creative/spectator players, or fluid-submerged targets.
     */
    public static boolean isValidEnemy(CaveSpider attacker, @Nullable LivingEntity candidate) {
        if (candidate == null
                || candidate == attacker
                || !candidate.isAlive()
                || candidate.isRemoved()
                || candidate.isInvulnerable()
                || candidate instanceof ArmorStand
                || MinminSpiderModule.isMinminSpider(candidate)
                || SilenceCreeperModule.isSilenceCreeper(candidate)
                || FreakCatModule.isInCutscene(candidate)
                || FreakCatVictimTracker.isVictimProtectedInCutscene(candidate)) {
            return false;
        }
        if (candidate instanceof Player player
                && (player.isCreative()
                || player.isSpectator()
                || attacker.level().getDifficulty() == Difficulty.PEACEFUL)) {
            return false;
        }
        if (candidate.isInWater() || candidate.isInLava()) {
            return false;
        }
        if (attacker.level() instanceof ServerLevel level) {
            MinminRuntimeState runtime = getOrCreateState(attacker);
            BlockPos nest = MinminHordeManager.getBoundNest(level, runtime, level.getGameTime());
            if (nest != null && !MinminSpiderMath.isWithinNestTether(
                    candidate.getX(), candidate.getY(), candidate.getZ(),
                    nest.getX(), nest.getY(), nest.getZ())) {
                return false;
            }
        }
        return true;
    }

    static boolean isInsideCobweb(Level level, CaveSpider spider, BlockPos.MutableBlockPos scratch) {
        scratch.set(spider.getBlockX(), spider.getBlockY(), spider.getBlockZ());
        return level.getBlockState(scratch).is(Blocks.COBWEB);
    }

    /**
     * Enables true 3D free crawling inside cobwebs (climbing up stacked webs, descending out of
     * ceiling webs toward enemies/horde below, or crawling freely sideways suspended in mid-air webs).
     */
    private static void handleFreeCobwebCrawling(CaveSpider spider, MinminRuntimeState runtime) {
        spider.fallDistance = 0.0f;
        double goalX;
        double goalY;
        double goalZ;
        boolean hasGoal;

        LivingEntity target = spider.getTarget();
        if (target != null && target.isAlive()) {
            goalX = target.getX();
            goalY = target.getY() + target.getBbHeight() * 0.25;
            goalZ = target.getZ();
            hasGoal = true;
        } else if (runtime.hasDesiredMove) {
            goalX = runtime.desiredMoveX;
            goalY = runtime.desiredMoveY;
            goalZ = runtime.desiredMoveZ;
            hasGoal = true;
        } else {
            goalX = spider.getX();
            goalY = spider.getY();
            goalZ = spider.getZ();
            hasGoal = false;
        }

        Vec3 cur = spider.getDeltaMovement();
        if (!hasGoal) {
            // Suspended freely inside web without dropping when no downward goal exists
            if (!spider.onGround()) {
                double sway = Math.sin((spider.tickCount + spider.getId() * 7L) * 0.14) * 0.03;
                spider.setDeltaMovement(cur.x * 0.85, sway, cur.z * 0.85);
                runtime.webClimbingUntilTick = spider.tickCount + 2L;
            }
            return;
        }

        double dx = goalX - spider.getX();
        double dy = goalY - spider.getY();
        double dz = goalZ - spider.getZ();
        double horizLenSqr = dx * dx + dz * dz;

        // Calm nest crawling: smooth gentle 3D motion staying strictly inside cobweb threads!
        if (runtime.calmNestCrawling && (target == null || !target.isAlive())) {
            double maxStep = 0.065;
            double vx = Mth.clamp(dx * 0.25, -maxStep, maxStep);
            double vy = Mth.clamp(dy * 0.25, -maxStep, maxStep);
            double vz = Mth.clamp(dz * 0.25, -maxStep, maxStep);
            spider.setDeltaMovement(vx, vy, vz);
            if (horizLenSqr > 0.0025) {
                float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0f;
                spider.setYRot(yaw);
                spider.yBodyRot = yaw;
                spider.yHeadRot = yaw;
            }
            runtime.webClimbingUntilTick = spider.tickCount + 3L;
            return;
        }

        double vy;
        if (dy > 0.18) {
            vy = 0.16;
            runtime.webClimbingUntilTick = spider.tickCount + 3L;
        } else if (dy < -0.18) {
            vy = -0.16;
            runtime.webClimbingUntilTick = spider.tickCount + 3L;
        } else if (!spider.onGround()) {
            // Neutralize gravity so spider crawls freely sideways through suspended mid-air cobwebs!
            vy = 0.0;
            runtime.webClimbingUntilTick = spider.tickCount + 3L;
        } else {
            // Standing on floor inside cobweb with flat-level goal -> preserve normal fast ground locomotion
            return;
        }

        double vx = cur.x;
        double vz = cur.z;
        if (!spider.onGround() && horizLenSqr > 0.04) {
            double horizLen = Math.sqrt(horizLenSqr);
            vx = (dx / horizLen) * 0.18;
            vz = (dz / horizLen) * 0.18;
        }
        spider.setDeltaMovement(vx, vy, vz);
    }

    public static boolean isFluidHazardous(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        if (!level.getFluidState(pos).isEmpty()) {
            return true;
        }
        BlockPos below = pos.below();
        return level.getBlockState(pos).isAir() && !level.getFluidState(below).isEmpty();
    }

    /**
     * Zero-allocation fluid hazard check using a caller-owned {@link BlockPos.MutableBlockPos}.
     */
    static boolean isFluidHazardous(Level level, int x, int y, int z, BlockPos.MutableBlockPos scratch) {
        scratch.set(x, y, z);
        if (!level.isLoaded(scratch)) {
            return false;
        }
        if (!level.getFluidState(scratch).isEmpty()) {
            return true;
        }
        if (!level.getBlockState(scratch).isAir()) {
            return false;
        }
        scratch.set(x, y - 1, z);
        return !level.getFluidState(scratch).isEmpty();
    }

    /**
     * Zero-allocation check whether taking a direct step toward {@code (targetX, targetZ)} stays
     * completely clear of water and lava so fast direct {@code MoveControl} steering never enters fluids.
     */
    static boolean isDirectStepSafeFromFluid(
            Level level,
            CaveSpider spider,
            BlockPos.MutableBlockPos scratch,
            double targetX,
            double targetZ
    ) {
        double dx = targetX - spider.getX();
        double dz = targetZ - spider.getZ();
        double lenSqr = dx * dx + dz * dz;
        if (lenSqr < 1.0e-4) {
            return true;
        }
        double len = Math.sqrt(lenSqr);
        double step = Math.min(1.0, len);
        int footY = Mth.floor(spider.getY());
        int aheadX = Mth.floor(spider.getX() + (dx / len) * step);
        int aheadZ = Mth.floor(spider.getZ() + (dz / len) * step);
        if (isFluidHazardous(level, aheadX, footY, aheadZ, scratch)) {
            return false;
        }
        return !isFluidHazardous(level, Mth.floor(targetX), footY, Mth.floor(targetZ), scratch);
    }

    private static void spawnInitialHordeSiblings(
            ServerLevel level,
            CaveSpider anchor,
            MinminRuntimeState runtime,
            UUID hordeId,
            int targetSize
    ) {
        int existing = MinminHordeManager.getAliveHordeCount(level, hordeId);
        int toSpawn = Math.max(0, MinminSpiderMath.clampHordeSize(targetSize) - Math.max(1, existing));
        RandomSource random = anchor.getRandom();
        BlockPos.MutableBlockPos scratch = runtime.scratchPos;
        int footY = Mth.floor(anchor.getY());
        for (int i = 0; i < toSpawn; i++) {
            double spawnX = anchor.getX();
            double spawnY = anchor.getY();
            double spawnZ = anchor.getZ();
            for (int attempt = 0; attempt < 5; attempt++) {
                double angle = random.nextDouble() * Math.PI * 2.0;
                double radius = 0.25 + random.nextDouble() * 0.95;
                double cx = anchor.getX() + Math.cos(angle) * radius;
                double cz = anchor.getZ() + Math.sin(angle) * radius;
                int bx = Mth.floor(cx);
                int bz = Mth.floor(cz);
                scratch.set(bx, footY, bz);
                if (level.getBlockState(scratch).getCollisionShape(level, scratch).isEmpty()
                        && !isFluidHazardous(level, bx, footY, bz, scratch)) {
                    spawnX = cx;
                    spawnZ = cz;
                    break;
                }
            }
            MinminHordeManager.spawnHordeMember(level, spawnX, spawnY, spawnZ, hordeId, targetSize);
        }
    }

    private static void steerOutOfFluid(ServerLevel level, CaveSpider spider, MinminRuntimeState runtime) {
        if (spider.tickCount < runtime.nextFluidEscapeTick) {
            return;
        }
        runtime.nextFluidEscapeTick = spider.tickCount + 5L;
        spider.getNavigation().stop();
        int ox = spider.getBlockX();
        int oy = spider.getBlockY();
        int oz = spider.getBlockZ();
        BlockPos.MutableBlockPos cursor = runtime.scratchPos;
        for (int r = 1; r <= 5; r++) {
            for (int cardinalPass = 0; cardinalPass < 2; cardinalPass++) {
                boolean wantCardinal = cardinalPass == 0;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.abs(dx) != r && Math.abs(dz) != r) {
                            continue;
                        }
                        boolean isCardinal = dx == 0 || dz == 0;
                        if (isCardinal != wantCardinal) {
                            continue;
                        }
                        int wx = ox + dx;
                        int wz = oz + dz;
                        // Check same-level shore (oy) and 1-block-higher bank (oy + 1) to escape sunk holes!
                        for (int dy = 0; dy <= 1; dy++) {
                            int wy = oy + dy;
                            cursor.set(wx, wy, wz);
                            if (!level.getFluidState(cursor).isEmpty()
                                    || !level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
                                continue;
                            }
                            cursor.set(wx, wy - 1, wz);
                            if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
                                double vx = wx + 0.5 - spider.getX();
                                double vz = wz + 0.5 - spider.getZ();
                                double len = Math.sqrt(vx * vx + vz * vz);
                                if (len > 1.0e-4) {
                                    double vy = dy > 0 ? 0.44 : 0.34;
                                    spider.setDeltaMovement((vx / len) * 0.38, vy, (vz / len) * 0.38);
                                    return;
                                }
                            }
                        }
                    }
                }
            }
        }
        Vec3 cur = spider.getDeltaMovement();
        spider.setDeltaMovement(cur.x, 0.32, cur.z);
    }

    static void syncActionFlags(CaveSpider spider, MinminRuntimeState runtime) {
        if (!(spider instanceof IsDeathMobData data)) {
            return;
        }
        boolean biting = spider.tickCount <= runtime.biteAnimUntilTick;
        boolean breeding = spider.tickCount <= runtime.breedAnimUntilTick;
        boolean climbing = spider.isClimbing() || spider.tickCount <= runtime.webClimbingUntilTick;
        data.isdeath$setActionFlags(MinminSpiderMath.packActionFlags(biting, breeding, climbing));
    }
}
