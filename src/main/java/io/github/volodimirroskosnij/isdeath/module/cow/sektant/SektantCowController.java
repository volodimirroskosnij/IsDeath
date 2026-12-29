package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatController;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime state machine, shared per-Sacred-Cow threat cache, Totem Blessing aura, liquid-surface
 * walking, holy audio, sacrilege curse enforcement, and Guardian conversion logic for {@link SektantCowModule}.
 */
public final class SektantCowController {

    public static final String NBT_ROLE_DECIDED = "roleDecided";
    public static final String NBT_IS_SACRED = "isSacred";
    public static final String NBT_GUARDIAN_VARIANT = "guardianVariant";

    private static final double SACRED_FLEE_SPEED_SQR_THRESHOLD = 0.014;
    private static final int SACRED_AMBIENT_PARTICLE_INTERVAL = 15;
    private static final int SACRED_HOLY_CHIME_INTERVAL = 85;
    private static final int SACRED_FLEE_CHIME_INTERVAL = 38;
    private static final int SACRED_LIQUID_RIPPLE_INTERVAL = 10;
    private static final int SHARED_THREAT_CACHE_TTL_TICKS = 4;
    private static final int GUARDIAN_SACRED_CACHE_TTL_TICKS = 10;

    static final class RuntimeState {
        boolean roleResolved;
        boolean sacred;
        int variant;
        boolean trackerRegistered;
        int headbuttAnimTicks;
        boolean guardianCharging;
        final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

        // Shared threat cache (populated on Sacred Cow, read by all escorting Guardians -> O(1) scans per herd!)
        long threatCacheTick = -1L;
        List<LivingEntity> cachedThreats = List.of();

        // Cached nearest Sacred Cow (populated on Guardian Cow -> shared by attack & escort goals!)
        @Nullable
        Cow cachedSacred;
        long sacredCacheTick = -1L;
        double sacredCacheRange;
    }

    private SektantCowController() {
    }

    static RuntimeState getOrCreateRuntime(Mob mob) {
        if (mob instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof RuntimeState existing) {
                return existing;
            }
            RuntimeState created = new RuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new RuntimeState();
    }

    @Nullable
    static RuntimeState getExistingRuntime(IsDeathMobData data) {
        return data.isdeath$getRuntimeData() instanceof RuntimeState rt ? rt : null;
    }

    private static SektantCowModule resolveModule() {
        return ModuleRegistry.get(SektantCowModule.ID) instanceof SektantCowModule registered
                ? registered
                : new SektantCowModule();
    }

    public static void preConfigureExplicitRole(Cow cow, boolean sacred, int variant) {
        if (cow instanceof IsDeathMobData data) {
            int clamped = SektantCowMath.clampVariant(variant);
            CompoundTag state = data.isdeath$getModuleState();
            state.putBoolean(NBT_ROLE_DECIDED, true);
            state.putBoolean(NBT_IS_SACRED, sacred);
            state.putInt(NBT_GUARDIAN_VARIANT, clamped);
            RuntimeState rt = getOrCreateRuntime(cow);
            rt.roleResolved = true;
            rt.sacred = sacred;
            rt.variant = clamped;
        }
    }

    /**
     * Spawns an adult Cow with an explicit {@code sektant} role (Sacred or Guardian with specific skin 0..9).
     */
    public static void spawnWithExplicitRole(Cow cow, ServerLevel level, boolean sacred, int variant) {
        preConfigureExplicitRole(cow, sacred, variant);
        MobModuleSpawnService.spawnWithExplicitModule(cow, level, resolveModule());
    }

    public static void onAttach(Cow cow, CompoundTag state, boolean initialSpawn) {
        if (!state.getBoolean(NBT_ROLE_DECIDED)) {
            boolean rolledSacred = SektantCowMath.isSacredRoll(
                    cow.getRandom().nextInt(SektantCowMath.ROLL_DENOMINATOR));
            int rolledVariant = cow.getRandom().nextInt(SektantCowMath.GUARDIAN_VARIANT_COUNT);
            state.putBoolean(NBT_ROLE_DECIDED, true);
            state.putBoolean(NBT_IS_SACRED, rolledSacred);
            state.putInt(NBT_GUARDIAN_VARIANT, rolledVariant);
        }

        boolean sacred = state.getBoolean(NBT_IS_SACRED);
        int variant = SektantCowMath.clampVariant(state.getInt(NBT_GUARDIAN_VARIANT));
        state.putInt(NBT_GUARDIAN_VARIANT, variant);

        RuntimeState rt = getOrCreateRuntime(cow);
        rt.roleResolved = true;
        rt.sacred = sacred;
        rt.variant = variant;

        applyVanillaCowBaseStats(cow, initialSpawn);
        syncRoleAndVariant(cow, sacred, variant);

        if (sacred) {
            configureSacredLiquidWalking(cow);
            if (cow.isPassenger()) {
                cow.stopRiding();
            }
            TotemBlessingService.ensurePermanentSacredTotem(cow);
            if (cow.level() instanceof ServerLevel level) {
                SacredCowTracker.register(level, cow);
                rt.trackerRegistered = true;
            }
        }
    }

    private static void configureSacredLiquidWalking(Cow cow) {
        if (cow instanceof IsDeathMobData data) {
            data.isdeath$setNavigation(new SacredLiquidPathNavigation(cow, cow.level()));
        }
        cow.setPathfindingMalus(BlockPathTypes.WATER, 0.0f);
        cow.setPathfindingMalus(BlockPathTypes.WATER_BORDER, 0.0f);
        cow.setPathfindingMalus(BlockPathTypes.LAVA, 0.0f);
        cow.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 0.0f);
        cow.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, 0.0f);
    }

    private static void applyVanillaCowBaseStats(Cow cow, boolean initialSpawn) {
        AttributeInstance maxHealth = cow.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(SektantCowMath.GUARDIAN_MAX_HEALTH);
        }
        AttributeInstance speed = cow.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.setBaseValue(SektantCowMath.GUARDIAN_MOVEMENT_SPEED);
        }
        if (initialSpawn || cow.getHealth() > (float) SektantCowMath.GUARDIAN_MAX_HEALTH) {
            cow.setHealth((float) SektantCowMath.GUARDIAN_MAX_HEALTH);
        }
    }

    public static void syncRoleAndVariant(Cow cow, boolean sacred, int variant) {
        if (cow instanceof IsDeathMobData data) {
            int encoded = SektantCowMath.encodeSyncState(sacred, variant);
            if (data.isdeath$getModuleInt() != encoded) {
                data.isdeath$setModuleInt(encoded);
            }
        }
    }

    public static boolean isStateSacred(CompoundTag state) {
        return state.getBoolean(NBT_ROLE_DECIDED) && state.getBoolean(NBT_IS_SACRED);
    }

    public static int getStateVariant(CompoundTag state) {
        return SektantCowMath.clampVariant(state.getInt(NBT_GUARDIAN_VARIANT));
    }

    /**
     * Returns {@code true} when {@code candidate} is a plain adult vanilla Cow (including stubs)
     * that a Guardian Cow may convert into another Guardian Cow (never a Sacred Cow).
     */
    public static boolean isConvertiblePlainCow(@Nullable Cow candidate) {
        return candidate != null
                && candidate.getType() == EntityType.COW
                && !candidate.isBaby()
                && candidate.isAlive()
                && !candidate.isRemoved()
                && !SektantCowModule.isSektantCow(candidate)
                && !PhantomChickenManager.isPhantom(candidate);
    }

    /**
     * Converts a plain adult Cow into a Guardian Cow with a random poor-village skin (0..9).
     * Converted cows are guaranteed to NEVER roll the 1% Sacred Cow chance.
     */
    public static boolean convertPlainCowToGuardian(Cow target, ServerLevel level) {
        if (!isConvertiblePlainCow(target) || !(target instanceof IsDeathMobData data)) {
            return false;
        }
        int variant = target.getRandom().nextInt(SektantCowMath.GUARDIAN_VARIANT_COUNT);
        data.isdeath$setRolled(true);
        data.isdeath$setModuleId(SektantCowModule.ID);
        CompoundTag state = data.isdeath$getModuleState();
        state.putBoolean(NBT_ROLE_DECIDED, true);
        state.putBoolean(NBT_IS_SACRED, false);
        state.putInt(NBT_GUARDIAN_VARIANT, variant);
        resolveModule().onAttach(target, state, false);
        data.isdeath$setAiApplied(true);

        level.playSound(null, target.blockPosition(), SoundEvents.COW_AMBIENT,
                SoundSource.NEUTRAL, 0.85f, 1.15f);
        level.sendParticles(
                ParticleTypes.HAPPY_VILLAGER,
                target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                8, 0.45, 0.35, 0.45, 0.03
        );
        return true;
    }

    /**
     * Cached nearest Sacred Cow lookup for a Guardian Cow (shared across attack and escort goals,
     * refreshed every 10 ticks or immediately on removal/range expansion).
     */
    @Nullable
    static Cow resolveCachedSacredCow(ServerLevel level, Cow guardian, double maxRange) {
        RuntimeState rt = getOrCreateRuntime(guardian);
        long now = level.getGameTime();
        long elapsed = now - rt.sacredCacheTick;
        boolean cacheFresh = rt.sacredCacheTick >= 0L
                && elapsed >= 0L
                && elapsed < GUARDIAN_SACRED_CACHE_TTL_TICKS;
        Cow cached = rt.cachedSacred;
        if (cached != null) {
            if (cached.isRemoved() || !cached.isAlive() || cached.level() != level) {
                rt.cachedSacred = null;
            } else if (cacheFresh) {
                return guardian.distanceToSqr(cached) <= maxRange * maxRange ? cached : null;
            }
        } else if (cacheFresh && maxRange <= rt.sacredCacheRange) {
            return null;
        }

        double queryRange = Math.max(maxRange, SektantCowMath.GUARDIAN_SEARCH_RADIUS);
        Cow found = SacredCowTracker.findNearestSacredCow(level, guardian, queryRange);
        rt.cachedSacred = found;
        rt.sacredCacheTick = now;
        rt.sacredCacheRange = queryRange;
        if (found == null) {
            return null;
        }
        return guardian.distanceToSqr(found) <= maxRange * maxRange ? found : null;
    }

    /**
     * Returns a shared, cached snapshot of valid non-Cow living targets within leash distance of {@code sacred},
     * refreshed at most once every 4 game ticks regardless of how many Guardians are defending her.
     */
    static List<LivingEntity> getCachedThreatsNearSacred(ServerLevel level, Cow sacred) {
        RuntimeState rt = getOrCreateRuntime(sacred);
        long now = level.getGameTime();
        long elapsed = now - rt.threatCacheTick;
        if (rt.threatCacheTick >= 0L && elapsed >= 0L && elapsed < SHARED_THREAT_CACHE_TTL_TICKS) {
            return rt.cachedThreats;
        }
        AABB box = sacred.getBoundingBox().inflate(SektantCowMath.GUARDIAN_ESCORT_LEASH_RADIUS);
        List<LivingEntity> threats = level.getEntitiesOfClass(
                LivingEntity.class,
                box,
                candidate -> GuardianZealotAttackGoal.isValidTarget(candidate)
                        && sacred.distanceToSqr(candidate) <= SektantCowMath.GUARDIAN_ESCORT_LEASH_RADIUS_SQR
        );
        rt.cachedThreats = threats;
        rt.threatCacheTick = now;
        return threats;
    }

    public static void triggerHeadbuttAnimation(Cow guardian) {
        RuntimeState rt = getOrCreateRuntime(guardian);
        rt.headbuttAnimTicks = SektantCowMath.GUARDIAN_HEADBUTT_ANIM_TICKS;
        updateGuardianActionFlags(guardian, rt);
    }

    public static void setGuardianCharging(Cow guardian, boolean charging) {
        RuntimeState rt = getOrCreateRuntime(guardian);
        if (rt.guardianCharging != charging) {
            rt.guardianCharging = charging;
            updateGuardianActionFlags(guardian, rt);
        }
    }

    public static void tick(Cow cow, CompoundTag state) {
        if (!(cow.level() instanceof ServerLevel level)) {
            return;
        }
        RuntimeState rt = getOrCreateRuntime(cow);
        if (!rt.roleResolved) {
            rt.sacred = isStateSacred(state);
            rt.variant = getStateVariant(state);
            rt.roleResolved = true;
            syncRoleAndVariant(cow, rt.sacred, rt.variant);
        }

        if (cow.isInLove()) {
            cow.resetLove();
        }

        if (rt.sacred) {
            tickSacredCow(level, cow, rt);
        } else {
            tickGuardianCow(level, cow, rt);
        }
    }

    private static void tickSacredCow(ServerLevel level, Cow cow, RuntimeState rt) {
        if (!rt.trackerRegistered) {
            SacredCowTracker.register(level, cow);
            rt.trackerRegistered = true;
        }
        TotemBlessingService.ensurePermanentSacredTotem(cow);
        if (cow.isPassenger()) {
            cow.stopRiding();
        }
        if (cow.getTarget() != null) {
            cow.setTarget(null);
        }

        boolean walkingOnLiquid = maintainLiquidSurfaceWalk(level, cow, rt);
        int staggeredTick = cow.tickCount + cow.getId();

        if (Math.floorMod(staggeredTick, SektantCowMath.TOTEM_AURA_SCAN_INTERVAL_TICKS) == 0) {
            broadcastTotemBlessingAura(level, cow);
        }

        boolean fleeing = false;
        if (cow instanceof IsDeathMobData data) {
            double horizSqr = cow.getDeltaMovement().horizontalDistanceSqr();
            fleeing = horizSqr > SACRED_FLEE_SPEED_SQR_THRESHOLD;
            byte flags = fleeing ? SektantCowMath.ACTION_FLAG_ACTIVE_MOVE : 0;
            if (data.isdeath$getActionFlags() != flags) {
                data.isdeath$setActionFlags(flags);
            }
        }

        if (Math.floorMod(staggeredTick, SACRED_AMBIENT_PARTICLE_INTERVAL) == 0) {
            level.sendParticles(
                    ParticleTypes.TOTEM_OF_UNDYING,
                    cow.getX(), cow.getY() + cow.getBbHeight() + 0.35, cow.getZ(),
                    2, 0.45, 0.25, 0.45, 0.02
            );
        }

        if (walkingOnLiquid && Math.floorMod(staggeredTick, SACRED_LIQUID_RIPPLE_INTERVAL) == 0) {
            level.sendParticles(
                    ParticleTypes.END_ROD,
                    cow.getX(), cow.getY() + 0.06, cow.getZ(),
                    3, 0.35, 0.03, 0.35, 0.01
            );
        }

        if (fleeing && Math.floorMod(staggeredTick, SACRED_FLEE_CHIME_INTERVAL) == 0) {
            level.playSound(null, cow.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                    SoundSource.NEUTRAL, 0.55f, 1.35f + cow.getRandom().nextFloat() * 0.2f);
        } else if (Math.floorMod(staggeredTick, SACRED_HOLY_CHIME_INTERVAL) == 0) {
            playSacredAuraChime(level, cow);
        }
    }

    /**
     * Keeps the Sacred Cow floating cleanly onto and walking atop ANY liquid surface (water, lava, modded fluids),
     * reusing a mutable block-pos buffer for zero per-tick allocations.
     */
    private static boolean maintainLiquidSurfaceWalk(ServerLevel level, Cow cow, RuntimeState rt) {
        int bx = cow.getBlockX();
        int by = cow.getBlockY();
        int bz = cow.getBlockZ();
        BlockPos.MutableBlockPos cursor = rt.scratchPos;

        cursor.set(bx, by, bz);
        FluidState feetFluid = level.getFluidState(cursor);
        if (!feetFluid.isEmpty()) {
            cursor.set(bx, by + 1, bz);
            FluidState aboveFluid = level.getFluidState(cursor);
            double surfaceY = by + Math.max(0.5, feetFluid.getAmount() / 9.0);
            if (!aboveFluid.isEmpty() || cow.getY() < surfaceY - 0.06) {
                Vec3 dm = cow.getDeltaMovement();
                cow.setDeltaMovement(dm.x, Math.max(dm.y, 0.16), dm.z);
                cow.fallDistance = 0.0f;
            } else {
                if (cow.getY() < surfaceY) {
                    cow.setPos(cow.getX(), surfaceY, cow.getZ());
                }
                Vec3 dm = cow.getDeltaMovement();
                if (dm.y < 0.0) {
                    cow.setDeltaMovement(dm.x, 0.0, dm.z);
                }
                cow.setOnGround(true);
                cow.fallDistance = 0.0f;
            }
            return true;
        }
        cursor.set(bx, by - 1, bz);
        if (!level.getFluidState(cursor).isEmpty()) {
            cow.fallDistance = 0.0f;
            return true;
        }
        return false;
    }

    private static void playSacredAuraChime(ServerLevel level, Cow cow) {
        float pitch = 1.2f + cow.getRandom().nextFloat() * 0.25f;
        level.playSound(null, cow.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.NEUTRAL, 0.65f, pitch);
        level.playSound(null, cow.blockPosition(), SoundEvents.BEACON_AMBIENT,
                SoundSource.NEUTRAL, 0.28f, 1.45f);
    }

    /**
     * Replaces the plain cow moo on the Sacred Cow with celestial bell &amp; choir chimes.
     */
    public static void playSacredAmbientSound(Cow cow) {
        float pitch = 1.25f + cow.getRandom().nextFloat() * 0.2f;
        cow.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.75f, pitch);
        cow.playSound(SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, 0.45f, 1.15f + cow.getRandom().nextFloat() * 0.15f);
    }

    /**
     * Replaces the vanilla hurt grunt on the Sacred Cow with a resonant sacred bell chime.
     */
    public static void playSacredHurtSound(Cow cow) {
        cow.playSound(SoundEvents.BELL_BLOCK, 0.85f, 1.55f);
        cow.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.65f, 1.45f);
    }

    /**
     * Grants infinite-duration {@code isdeath:totem_blessing} to all eligible living entities
     * within 10 blocks of the Sacred Cow. Entities that already hold the effect or are banned are skipped inline.
     */
    public static int broadcastTotemBlessingAura(ServerLevel level, Cow sacredCow) {
        AABB box = sacredCow.getBoundingBox().inflate(SektantCowMath.TOTEM_AURA_RADIUS);
        List<LivingEntity> eligible = level.getEntitiesOfClass(
                LivingEntity.class,
                box,
                target -> target != sacredCow
                        && target.isAlive()
                        && !target.isSpectator()
                        && !PhantomChickenManager.isPhantom(target)
                        && !TotemBlessingService.isTotemBanned(target)
                        && !target.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                        && sacredCow.distanceToSqr(target) <= SektantCowMath.TOTEM_AURA_RADIUS_SQR
        );
        int blessed = 0;
        for (LivingEntity target : eligible) {
            if (TotemBlessingService.applyTotemBlessingIfEligible(target, true)) {
                blessed++;
            }
        }
        return blessed;
    }

    private static void tickGuardianCow(ServerLevel level, Cow cow, RuntimeState rt) {
        if (rt.headbuttAnimTicks > 0) {
            rt.headbuttAnimTicks--;
            updateGuardianActionFlags(cow, rt);
        }

        if (Math.floorMod(cow.tickCount + cow.getId(), SektantCowMath.GUARDIAN_CONVERSION_INTERVAL_TICKS) == 0) {
            tryConvertNearbyPlainCows(level, cow);
        }
    }

    public static int tryConvertNearbyPlainCows(ServerLevel level, Cow guardian) {
        AABB box = guardian.getBoundingBox().inflate(SektantCowMath.GUARDIAN_CONVERSION_REACH);
        List<Cow> nearbyCows = level.getEntitiesOfClass(
                Cow.class,
                box,
                other -> isConvertiblePlainCow(other)
                        && guardian.distanceToSqr(other) <= SektantCowMath.GUARDIAN_CONVERSION_REACH_SQR
        );
        int converted = 0;
        for (Cow other : nearbyCows) {
            if (convertPlainCowToGuardian(other, level)) {
                converted++;
            }
        }
        return converted;
    }

    private static void updateGuardianActionFlags(Cow cow, RuntimeState rt) {
        if (cow instanceof IsDeathMobData data) {
            byte flags = 0;
            if (rt.guardianCharging) {
                flags |= SektantCowMath.ACTION_FLAG_ACTIVE_MOVE;
            }
            if (rt.headbuttAnimTicks > 0) {
                flags |= SektantCowMath.ACTION_FLAG_HEADBUTT;
            }
            if (data.isdeath$getActionFlags() != flags) {
                data.isdeath$setActionFlags(flags);
            }
        }
    }

    @Nullable
    public static Boolean handleHurt(Cow cow, DamageSource source, float amount) {
        if (!SektantCowModule.isSacredCow(cow) || FreakCatController.isAnyDeliveringRipKill()) {
            return null;
        }
        LivingEntity attacker = resolveLivingAttacker(source);
        if (attacker != null && attacker != cow) {
            TotemBlessingService.banFromTotems(attacker);
        }
        return null;
    }

    @Nullable
    public static LivingEntity resolveLivingAttacker(DamageSource source) {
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

    @Nullable
    public static InteractionResult handleInteract(Cow cow, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.is(Items.BUCKET) || stack.is(Items.WHEAT) || cow.isFood(stack)) {
            return InteractionResult.FAIL;
        }
        if (SektantCowModule.isSacredCow(cow) && stack.is(Items.LEAD)) {
            return InteractionResult.FAIL;
        }
        return null;
    }

    public static void onCleanup(Cow cow) {
        if (cow.level() instanceof ServerLevel level) {
            SacredCowTracker.unregister(level, cow.getUUID());
        }
    }
}
